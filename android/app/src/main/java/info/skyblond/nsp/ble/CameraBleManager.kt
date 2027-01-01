package info.skyblond.nsp.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID

private const val TAG = "CameraBleManager"

/**
 * Thin wrapper around one GATT connection to the camera.
 *
 * Android's GATT stack only allows ONE outstanding operation at a time (a second request is
 * silently rejected with `false`), so every characteristic / descriptor write goes through a
 * FIFO [GattOperationQueue] that drains on the matching callback. Stack refusals are retried
 * with bounded backoff, an operation watchdog releases the queue if a callback never arrives
 * (and discards that operation's late callback), and a session generation guard drops stale
 * callbacks from closed GATT instances.
 *
 * All state is touched on the main looper; callbacks are dispatched there as well.
 */
@SuppressLint("MissingPermission")
class CameraBleManager(
    private val context: Context,
    private val listener: BleListener
) : BluetoothGattCallback() {

    interface BleListener {
        fun onEvent(event: BleEvent)
    }

    private sealed class GattOp(val characteristicUuid: UUID) {
        class WriteChar(
            val characteristic: BluetoothGattCharacteristic,
            val data: ByteArray
        ) : GattOp(characteristic.uuid)

        class WriteCccd(
            val descriptor: BluetoothGattDescriptor,
            characteristicUuidRef: UUID,
            val value: ByteArray
        ) : GattOp(characteristicUuidRef)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val opQueue = GattOperationQueue<GattOp>(MAX_ATTEMPTS, RETRY_BASE_DELAY_MS)

    private var gatt: BluetoothGatt? = null
    private var servicesDiscovered = false
    private var sessionGeneration = 0L

    private var retryRunnable: Runnable? = null
    private var opWatchdogRunnable: Runnable? = null
    private var mtuWatchdogRunnable: Runnable? = null
    private var discoveryWatchdogRunnable: Runnable? = null

    // Operations abandoned by the operation watchdog; their late callbacks must be discarded
    // instead of completing whatever operation is in flight now.
    private val abandonedUuids = ArrayDeque<UUID>()

    @Volatile
    var isConnected: Boolean = false
        private set

    fun connect(device: BluetoothDevice) {
        runOnMain {
            Log.i(TAG, "Connecting to ${device.address} (${device.name ?: "no name"})")
            sessionGeneration++
            val previous = gatt
            gatt = null
            isConnected = false
            resetState()
            previous?.close()
            val created = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
            if (created == null) {
                emitError("connectGatt returned null for ${device.address}")
                return@runOnMain
            }
            gatt = created
        }
    }

    fun disconnect() {
        runOnMain {
            Log.i(TAG, "Disconnecting")
            gatt?.disconnect()
        }
    }

    fun close() {
        runOnMain {
            Log.i(TAG, "Closing GATT")
            sessionGeneration++
            val previous = gatt
            gatt = null
            isConnected = false
            resetState()
            previous?.close()
        }
    }

    private fun resetState() {
        cancelScheduledRunnables()
        opQueue.clear()
        abandonedUuids.clear()
        servicesDiscovered = false
    }

    private fun cancelScheduledRunnables() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
        opWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        opWatchdogRunnable = null
        mtuWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        mtuWatchdogRunnable = null
        discoveryWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryWatchdogRunnable = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    /**
     * Must be called after [BleEvent.ServicesDiscovered] to enable PAIR indications
     * and NOT1 notifications. Writes are queued, so ordering is guaranteed.
     */
    fun prepare() {
        runOnMain {
            Log.i(TAG, "Preparing: enabling PAIR indications and NOT1 notifications")
            val gatt = this.gatt ?: run {
                emitError("Cannot prepare: gatt is null")
                return@runOnMain
            }
            val service = gatt.getService(SERVICE_UUID)
            if (service == null) {
                emitError("Nikon service not found")
                return@runOnMain
            }
            val pair = service.getCharacteristic(PAIR_UUID)
            val not1 = service.getCharacteristic(NOT1_UUID)
            val id = service.getCharacteristic(ID_UUID)
            val geo = service.getCharacteristic(GEO_UUID)
            if (pair == null || not1 == null) {
                emitError("Missing PAIR or NOT1 characteristic")
                return@runOnMain
            }
            val pairCccd = pair.getDescriptor(CCCD_UUID)
            if (pairCccd == null) {
                emitError("CCCD descriptor missing for ${pair.uuid}")
                return@runOnMain
            }
            val not1Cccd = not1.getDescriptor(CCCD_UUID)
            if (not1Cccd == null) {
                emitError("CCCD descriptor missing for ${not1.uuid}")
                return@runOnMain
            }
            Log.i(
                TAG,
                "PAIR properties=${pair.properties} NOT1 properties=${not1.properties} " +
                    "ID properties=${id?.properties} GEO properties=${geo?.properties}"
            )
            // Diagnostic: confirm setCharacteristicNotification actually took effect in the stack.
            val pairNotif = gatt.setCharacteristicNotification(pair, true)
            val not1Notif = gatt.setCharacteristicNotification(not1, true)
            Log.i(
                TAG,
                "setCharacteristicNotification(PAIR)=$pairNotif setCharacteristicNotification(NOT1)=$not1Notif " +
                    "(properties=0x${pair.properties.toString(16)}/0x${not1.properties.toString(16)})"
            )
            opQueue.enqueue(
                GattOp.WriteCccd(
                    descriptor = pairCccd,
                    characteristicUuidRef = PAIR_UUID,
                    value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                )
            )
            opQueue.enqueue(
                GattOp.WriteCccd(
                    descriptor = not1Cccd,
                    characteristicUuidRef = NOT1_UUID,
                    value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                )
            )
            Log.i(TAG, "CCCD enqueued; draining (queueSize=${opQueue.pendingSize})")
            drainQueue()
        }
    }

    fun writePairMessage(bytes: ByteArray) = enqueueWrite(PAIR_UUID, bytes, "PAIR")

    fun writeId(nameBytes: ByteArray) = enqueueWrite(ID_UUID, nameBytes, "ID")

    fun writeGeo(bytes: ByteArray) = enqueueWrite(GEO_UUID, bytes, "GEO")

    fun writeTime(bytes: ByteArray) = enqueueWrite(TIME_UUID, bytes, "TIME")

    /**
     * Best-effort read of camera identity over GATT: the standard Device Information service
     * (model string, battery level) and whether the Nikon service advertises a push channel
     * (NOT2, 0x200A). Any missing characteristic is simply skipped; this never errors out.
     */
    fun readCameraInfo() {
        runOnMain {
            val gatt = this.gatt ?: return@runOnMain
            val nikon = gatt.getService(SERVICE_UUID)
            val supportsPush = nikon?.getCharacteristic(NOT2_UUID) != null

            val dis = gatt.getService(DIS_SERVICE_UUID)
            val modelChar = dis?.getCharacteristic(DIS_MODEL_UUID)
            val batteryChar = dis?.getCharacteristic(DIS_BATTERY_UUID)

            val model: String? = modelChar?.let { c ->
                val bytes = c.value
                if (bytes != null && bytes.isNotEmpty()) String(bytes, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() } else null
            }
            val battery = batteryChar?.let { c ->
                val v = c.value?.firstOrNull()?.toInt()?.and(0xFF)
                if (v != null && v in 0..100) v else null
            }
            Log.i(TAG, "Camera info: model=$model battery=$battery push=$supportsPush")
            listener.onEvent(BleEvent.CameraInfoRead(CameraInfo(model = model, batteryPercent = battery, supportsCameraPush = supportsPush)))
        }
    }

    private fun enqueueWrite(uuid: UUID, data: ByteArray, label: String) {
        // Copy the payload synchronously: callers may reuse or mutate their buffer before the
        // queued op is actually dispatched on the main looper.
        val copy = data.copyOf()
        runOnMain {
            val gatt = this.gatt ?: run {
                emitError("Cannot write $label: gatt is null")
                return@runOnMain
            }
            val characteristic = gatt.getService(SERVICE_UUID)?.getCharacteristic(uuid) ?: run {
                emitError("Characteristic not found: $uuid")
                return@runOnMain
            }
            // Payloads here are stage messages (<= 41 bytes). Log if one would exceed the current
            // ATT limit, since GATT would otherwise split it into a long write.
            Log.i(TAG, "Queueing $label write (${copy.size} bytes)")
            opQueue.enqueue(GattOp.WriteChar(characteristic, copy))
            drainQueue()
        }
    }

    private fun drainQueue() {
        if (opQueue.hasInFlight) return
        val op = opQueue.beginNextDispatch() ?: return
        val gatt = this.gatt
        if (gatt == null || !isConnected) {
            // Report every dropped op against its characteristic so pending correlation (e.g. an
            // awaited pairing write / subscription) resolves instead of timing out.
            opQueue.clear().forEach { reportFailure(it, BluetoothGatt.GATT_FAILURE) }
            return
        }
        val gen = sessionGeneration
        val (accepted, statusLabel) = dispatchOp(gatt, op)
        Log.i(TAG, "attempt(${op.characteristicUuid}) accepted=$accepted ($statusLabel)")
        if (accepted) {
            Log.i(TAG, "GATT request accepted: ${op.characteristicUuid}")
            armOpWatchdog(gen, op)
            return
        }
        // Stack refused the request (busy / stack error). Surface it instead of hanging: a few
        // short retries, then fail with the owning characteristic's UUID so the pairing session
        // can retry the handshake instead of getting stuck forever.
        when (val outcome = opQueue.onDispatchRefused()) {
            is GattOperationQueue.RefusalOutcome.Retry -> {
                Log.w(
                    TAG,
                    "GATT refused ${op.characteristicUuid}: $statusLabel " +
                        "(attempt ${outcome.attempt + 1}/$MAX_ATTEMPTS), retrying in ${outcome.delayMs}ms"
                )
                retryRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    retryRunnable = null
                    if (gen != sessionGeneration) return@Runnable
                    drainQueue()
                }
                retryRunnable = runnable
                mainHandler.postDelayed(runnable, outcome.delayMs)
            }
            is GattOperationQueue.RefusalOutcome.Exhausted -> {
                Log.w(
                    TAG,
                    "GATT rejected ${op.characteristicUuid}: $statusLabel after $MAX_ATTEMPTS attempts; " +
                        "dropping ${outcome.dropped.size} queued op(s)"
                )
                reportFailure(outcome.operation, BluetoothGatt.GATT_FAILURE)
                outcome.dropped.forEach { reportFailure(it, BluetoothGatt.GATT_FAILURE) }
            }
            null -> Unit
        }
    }

    private fun reportFailure(op: GattOp, status: Int) {
        when (op) {
            is GattOp.WriteChar -> listener.onEvent(BleEvent.WriteDone(op.characteristicUuid, status))
            is GattOp.WriteCccd -> {
                Log.w(TAG, "Subscription failed for ${op.characteristicUuid}")
                listener.onEvent(BleEvent.WriteDone(op.characteristicUuid, status))
            }
        }
    }

    private fun armOpWatchdog(gen: Long, op: GattOp) {
        opWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            opWatchdogRunnable = null
            if (gen != sessionGeneration || opQueue.inFlight !== op) return@Runnable
            opQueue.onCallbackCompleted(op)
            // Remember the abandoned op so its late callback is discarded instead of
            // completing the operation dispatched next.
            abandonedUuids.addLast(op.characteristicUuid)
            Log.w(TAG, "GATT op timed out after ${OP_TIMEOUT_MS}ms: ${op.characteristicUuid}")
            when (op) {
                is GattOp.WriteChar -> {
                    listener.onEvent(BleEvent.WriteDone(op.characteristicUuid, BluetoothGatt.GATT_FAILURE))
                    drainQueue()
                }
                is GattOp.WriteCccd -> {
                    reportFailure(op, BluetoothGatt.GATT_FAILURE)
                    opQueue.clear().forEach { reportFailure(it, BluetoothGatt.GATT_FAILURE) }
                }
            }
        }
        opWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, OP_TIMEOUT_MS)
    }

    /** Drops the canonical first matching late callback for an op abandoned by the watchdog. */
    private fun discardIfAbandoned(uuid: UUID): Boolean {
        val index = abandonedUuids.indexOf(uuid)
        if (index < 0) return false
        abandonedUuids.removeAt(index)
        Log.i(TAG, "Ignoring late callback for abandoned op $uuid")
        return true
    }

    private fun dispatchOp(gatt: BluetoothGatt, op: GattOp): Pair<Boolean, String> = when (op) {
        is GattOp.WriteChar -> writeCharacteristicCompat(gatt, op.characteristic, op.data)
        is GattOp.WriteCccd -> writeDescriptorCompat(gatt, op.descriptor, op.value)
    }

    private fun writeCharacteristicCompat(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, data: ByteArray): Pair<Boolean, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val code = gatt.writeCharacteristic(c, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            (code == BluetoothStatusCodes.SUCCESS) to statusName(code)
        } else {
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            c.value = data
            @Suppress("DEPRECATION")
            val ok = gatt.writeCharacteristic(c)
            ok to if (ok) "SUCCESS" else "FAILED"
        }
    }

    private fun writeDescriptorCompat(gatt: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray): Pair<Boolean, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val code = gatt.writeDescriptor(d, value)
            (code == BluetoothStatusCodes.SUCCESS) to statusName(code)
        } else {
            @Suppress("DEPRECATION")
            d.value = value
            @Suppress("DEPRECATION")
            val ok = gatt.writeDescriptor(d)
            ok to if (ok) "SUCCESS" else "FAILED"
        }
    }

    private fun statusName(s: Int): String = when (s) {
        BluetoothStatusCodes.SUCCESS -> "SUCCESS"
        BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY -> "REQUEST_BUSY"
        BluetoothStatusCodes.ERROR_GATT_WRITE_NOT_ALLOWED -> "WRITE_NOT_ALLOWED"
        BluetoothStatusCodes.ERROR_UNKNOWN -> "UNKNOWN"
        else -> "status=$s"
    }

    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        runOnMain {
            if (gatt !== this.gatt) {
                Log.i(TAG, "Ignoring stale onConnectionStateChange status=$status newState=$newState")
                return@runOnMain
            }
            Log.i(TAG, "onConnectionStateChange status=$status newState=$newState")
            val wasConnected = isConnected
            if (status != BluetoothGatt.GATT_SUCCESS) {
                isConnected = false
                failAllQueuedOps()
                resetState()
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.disconnect()
                    emitError("Connection state change error: status=$status")
                    return@runOnMain
                }
                sessionGeneration++
                this.gatt = null
                // A failed connect (e.g. 133 GATT_ERROR) leaves the client holding stale state;
                // closing it avoids Android reusing the cached GATT instance on the next attempt.
                try { gatt.close() } catch (_: Exception) {}
                if (wasConnected && (status == GATT_CONN_TERMINATE_PEER_USER || status == GATT_CONN_TIMEOUT)) {
                    // The camera closed an established link (e.g. status=19 right after the
                    // handshake). That is a supervision-style drop, not a fatal error: report
                    // it as a disconnect so the session reconnects instead of surfacing an error.
                    Log.i(TAG, "Established link dropped by peer/supervision (status=$status); emitting Disconnected")
                    listener.onEvent(BleEvent.Disconnected(status))
                } else {
                    emitError("Connection state change error: status=$status")
                }
                return@runOnMain
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    isConnected = true
                    val gen = sessionGeneration
                    listener.onEvent(BleEvent.Connected)
                    armMtuWatchdog(gatt, gen)
                    if (!gatt.requestMtu(517)) {
                        cancelMtuWatchdog()
                        Log.w(TAG, "requestMtu refused; discovering services with default MTU")
                        discoverServicesOnce(gatt, gen, retriesLeft = 1)
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    isConnected = false
                    failAllQueuedOps()
                    sessionGeneration++
                    this.gatt = null
                    resetState()
                    try { gatt.close() } catch (_: Exception) {}
                    listener.onEvent(BleEvent.Disconnected())
                }
            }
        }
    }

    private fun failAllQueuedOps() {
        opQueue.clear().forEach { reportFailure(it, BluetoothGatt.GATT_FAILURE) }
    }

    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            cancelMtuWatchdog()
            Log.i(TAG, "onMtuChanged mtu=$mtu status=$status")
            // Proceed with service discovery whatever the MTU outcome: payloads are <= 41 bytes and
            // a refused MTU exchange must not stall the connection (previously it did).
            if (status == BluetoothGatt.GATT_SUCCESS) {
                listener.onEvent(BleEvent.MtuChanged(mtu))
            } else {
                Log.w(TAG, "MTU request failed: status=$status; continuing with default MTU")
            }
            discoverServicesOnce(gatt, sessionGeneration, retriesLeft = 1)
        }
    }

    /**
     * If the stack never delivers onMtuChanged the connection would sit in "Discovering"
     * forever, so fall through to service discovery with the default MTU instead.
     */
    private fun armMtuWatchdog(gatt: BluetoothGatt, gen: Long) {
        cancelMtuWatchdog()
        val runnable = Runnable {
            mtuWatchdogRunnable = null
            if (gen != sessionGeneration || gatt !== this.gatt || servicesDiscovered) return@Runnable
            Log.w(TAG, "onMtuChanged did not arrive in ${MTU_TIMEOUT_MS}ms; discovering services with default MTU")
            discoverServicesOnce(gatt, gen, retriesLeft = 1)
        }
        mtuWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, MTU_TIMEOUT_MS)
    }

    private fun cancelMtuWatchdog() {
        mtuWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        mtuWatchdogRunnable = null
    }

    /**
     * Android occasionally never delivers onServicesDiscovered (e.g. after a refused MTU
     * exchange or a stack hiccup). Re-issue the request once, then tear the link down so the
     * pairing session's reconnect logic can restart cleanly.
     */
    private fun discoverServicesOnce(gatt: BluetoothGatt, gen: Long, retriesLeft: Int) {
        if (servicesDiscovered || gatt !== this.gatt || gen != sessionGeneration) return
        discoveryWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryWatchdogRunnable = null
        val ok = gatt.discoverServices()
        if (!ok) {
            Log.w(TAG, "discoverServices returned false")
            emitError("Service discovery could not be started")
            return
        }
        val runnable = Runnable {
            discoveryWatchdogRunnable = null
            if (servicesDiscovered || gatt !== this.gatt || gen != sessionGeneration) return@Runnable
            if (retriesLeft > 0) {
                Log.w(TAG, "onServicesDiscovered did not arrive in time; re-requesting")
                discoverServicesOnce(gatt, gen, retriesLeft - 1)
            } else {
                Log.w(TAG, "Service discovery stalled; disconnecting")
                failAllQueuedOps()
                sessionGeneration++
                this.gatt = null
                isConnected = false
                resetState()
                try { gatt.close() } catch (_: Exception) {}
                emitError("Service discovery timed out")
            }
        }
        discoveryWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, DISCOVERY_TIMEOUT_MS)
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            Log.i(TAG, "onServicesDiscovered status=$status")
            discoveryWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
            discoveryWatchdogRunnable = null
            servicesDiscovered = status == BluetoothGatt.GATT_SUCCESS
            if (servicesDiscovered) {
                listener.onEvent(BleEvent.ServicesDiscovered)
            } else {
                emitError("Service discovery failed: status=$status")
            }
        }
    }

    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        val descriptorUuid = descriptor.uuid
        val charUuid = descriptor.characteristic.uuid
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            Log.i(TAG, "onDescriptorWrite descriptor=$descriptorUuid status=$status")
            if (discardIfAbandoned(charUuid)) return@runOnMain
            val inFlight = opQueue.inFlight as? GattOp.WriteCccd
            if (inFlight == null || inFlight.characteristicUuid != charUuid) {
                Log.i(TAG, "Ignoring stale onDescriptorWrite for $charUuid (in flight: ${opQueue.inFlight?.characteristicUuid})")
                return@runOnMain
            }
            opWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
            opWatchdogRunnable = null
            val completed = opQueue.onCallbackCompleted(inFlight)
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "Descriptor write failed for $charUuid: status=$status")
                listener.onEvent(BleEvent.WriteDone(charUuid, status))
                opQueue.clear().forEach { reportFailure(it, BluetoothGatt.GATT_FAILURE) }
                return@runOnMain
            }
            if (completed is GattOp.WriteCccd) {
                drainQueue()
                if (!opQueue.hasInFlight && opQueue.pendingSize == 0 &&
                    completed.characteristicUuid == NOT1_UUID
                ) {
                    listener.onEvent(BleEvent.SubscriptionsEnabled)
                }
            }
        }
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        val uuid = characteristic.uuid
        val copy = value.copyOf()
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            Log.i(TAG, "onCharacteristicChanged (API33) $uuid value=${copy.size} bytes")
            handleCharacteristicChanged(uuid, copy)
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ) {
        val uuid = characteristic.uuid
        @Suppress("DEPRECATION")
        val copy = characteristic.value?.copyOf() ?: byteArrayOf()
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            Log.i(TAG, "onCharacteristicChanged $uuid value=${copy.size} bytes")
            handleCharacteristicChanged(uuid, copy)
        }
    }

    private fun handleCharacteristicChanged(uuid: UUID, value: ByteArray) {
        when (uuid) {
            PAIR_UUID -> listener.onEvent(BleEvent.PairIndication(value))
            NOT1_UUID -> listener.onEvent(BleEvent.Not1Notification(value))
        }
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        val uuid = characteristic.uuid
        runOnMain {
            if (gatt !== this.gatt) return@runOnMain
            Log.i(TAG, "onCharacteristicWrite $uuid status=$status")
            if (discardIfAbandoned(uuid)) return@runOnMain
            val inFlight = opQueue.inFlight as? GattOp.WriteChar
            if (inFlight == null || inFlight.characteristicUuid != uuid) {
                Log.i(TAG, "Ignoring stale onCharacteristicWrite for $uuid (in flight: ${opQueue.inFlight?.characteristicUuid})")
                return@runOnMain
            }
            opWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
            opWatchdogRunnable = null
            opQueue.onCallbackCompleted(inFlight)
            listener.onEvent(BleEvent.WriteDone(uuid, status))
            drainQueue()
        }
    }

    private fun emitError(message: String) {
        Log.e(TAG, "emitError(path=queue-write) $message")
        listener.onEvent(BleEvent.Error(message))
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val RETRY_BASE_DELAY_MS = 250L
        private const val OP_TIMEOUT_MS = 8_000L
        private const val MTU_TIMEOUT_MS = 3_000L
        private const val DISCOVERY_TIMEOUT_MS = 6_000L
        private const val GATT_CONN_TIMEOUT = 8
        private const val GATT_CONN_TERMINATE_PEER_USER = 19
        val SERVICE_UUID = UUID.fromString("0000de00-3dd4-4255-8d62-6dc7b9bd5561")
        val PAIR_UUID = UUID.fromString("00002000-3dd4-4255-8d62-6dc7b9bd5561")
        val NOT1_UUID = UUID.fromString("00002008-3dd4-4255-8d62-6dc7b9bd5561")
        val ID_UUID = UUID.fromString("00002002-3dd4-4255-8d62-6dc7b9bd5561")
        val GEO_UUID = UUID.fromString("00002007-3dd4-4255-8d62-6dc7b9bd5561")
        val TIME_UUID = UUID.fromString("00002006-3dd4-4255-8d62-6dc7b9bd5561")
        val NOT2_UUID = UUID.fromString("0000200a-3dd4-4255-8d62-6dc7b9bd5561")
        val DIS_SERVICE_UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
        val DIS_MODEL_UUID = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb")
        val DIS_BATTERY_UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
