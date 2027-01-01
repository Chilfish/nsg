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
import android.util.Log
import java.util.UUID

private const val TAG = "CameraBleManager"

/**
 * Thin wrapper around one GATT connection to the camera.
 *
 * Android's GATT stack only allows ONE outstanding operation at a time (a second request is
 * silently rejected with `false`), so every characteristic / descriptor write goes through a
 * FIFO queue that drains on the matching callback. Older code fired descriptor writes and the
 * stage-1 pairing write without waiting, which intermittently dropped the pairing message.
 *
 * All state is touched on the caller's (main) looper; callbacks are posted there by the framework.
 */
@SuppressLint("MissingPermission")
class CameraBleManager(
    private val context: Context,
    private val listener: BleListener
) : BluetoothGattCallback() {

    interface BleListener {
        fun onEvent(event: BleEvent)
    }

    private sealed class QueueItem(val uuid: UUID) {
        var attempts = 0
        class Write(val characteristic: BluetoothGattCharacteristic, val data: ByteArray) : QueueItem(characteristic.uuid)
        class WriteDescriptor(val descriptor: BluetoothGattDescriptor, val value: ByteArray) : QueueItem(descriptor.uuid)
    }

    private var gatt: BluetoothGatt? = null
    private var pairCharacteristic: BluetoothGattCharacteristic? = null
    private var not1Characteristic: BluetoothGattCharacteristic? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    private val queue = ArrayDeque<QueueItem>()
    private var inFlight: QueueItem? = null
    private var servicesDiscovered = false

    fun connect(device: BluetoothDevice) {
        Log.i(TAG, "Connecting to ${device.address} (${device.name ?: "no name"})")
        gatt?.close()
        gatt = null
        resetState()
        gatt = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
            ?: run {
                emitError("connectGatt returned null for ${device.address}")
                null
            }
    }

    fun disconnect() {
        Log.i(TAG, "Disconnecting")
        gatt?.disconnect()
    }

    fun close() {
        Log.i(TAG, "Closing GATT")
        isConnected = false
        resetState()
        gatt?.close()
        gatt = null
    }

    private fun resetState() {
        discoveryWatchdog.removeCallbacksAndMessages(null)
        queue.clear()
        inFlight = null
        pairCharacteristic = null
        not1Characteristic = null
        servicesDiscovered = false
    }

    /**
     * Must be called after [BleEvent.ServicesDiscovered] to enable PAIR indications
     * and NOT1 notifications. Writes are queued, so ordering is guaranteed.
     */
    fun prepare() {
        Log.i(TAG, "Preparing: enabling PAIR indications and NOT1 notifications")
        val gatt = this.gatt ?: run {
            emitError("Cannot prepare: gatt is null")
            return
        }
        val service = gatt.getService(SERVICE_UUID) ?: run {
            emitError("Nikon service not found")
            return
        }
        val pair = service.getCharacteristic(PAIR_UUID)
        val not1 = service.getCharacteristic(NOT1_UUID)
        val id = service.getCharacteristic(ID_UUID)
        val geo = service.getCharacteristic(GEO_UUID)
        if (pair == null || not1 == null) {
            emitError("Missing PAIR or NOT1 characteristic")
            return
        }
        pairCharacteristic = pair
        not1Characteristic = not1
        Log.i(TAG, "PAIR properties=${pair.properties} NOT1 properties=${not1.properties} ID properties=${id?.properties} GEO properties=${geo?.properties}")
        enqueueDescriptor(pair, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE, "PAIR")
        enqueueDescriptor(not1, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE, "NOT1")
    }

    private fun enqueueDescriptor(characteristic: BluetoothGattCharacteristic, value: ByteArray, label: String) {
        val gatt = this.gatt ?: return
        val descriptor = characteristic.getDescriptor(CCCD_UUID) ?: run {
            emitError("CCCD descriptor missing for ${characteristic.uuid}")
            return
        }
        Log.i(TAG, "Queueing $label CCCD write on ${characteristic.uuid} (descriptor=${descriptor.uuid}, valueSize=${value.size})")
        // Diagnostic: confirm setCharacteristicNotification actually took effect in the stack.
        val notifOk = gatt.setCharacteristicNotification(characteristic, true)
        Log.i(TAG, "setCharacteristicNotification($label)=$notifOk (properties=0x${characteristic.properties.toString(16)})")
        queue.addLast(QueueItem.WriteDescriptor(descriptor, value))
        Log.i(TAG, "CCCD enqueued; draining (queueSize=${queue.size})")
        drainQueue()
    }

    fun writePairMessage(bytes: ByteArray) = writeCharacteristic(PAIR_UUID, bytes, "PAIR")

    fun writeId(nameBytes: ByteArray) = writeCharacteristic(ID_UUID, nameBytes, "ID")

    fun writeGeo(bytes: ByteArray) = writeCharacteristic(GEO_UUID, bytes, "GEO")

    fun writeTime(bytes: ByteArray) = writeCharacteristic(TIME_UUID, bytes, "TIME")

    /**
     * Best-effort read of camera identity over GATT: the standard Device Information service
     * (model string, battery level) and whether the Nikon service advertises a push channel
     * (NOT2, 0x200A). Any missing characteristic is simply skipped; this never errors out.
     */
    fun readCameraInfo() {
        val gatt = this.gatt ?: return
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

    private fun writeCharacteristic(uuid: UUID, data: ByteArray, label: String) {
        val gatt = this.gatt ?: run {
            emitError("Cannot write $label: gatt is null")
            return
        }
        val characteristic = gatt.getService(SERVICE_UUID)?.getCharacteristic(uuid) ?: run {
            emitError("Characteristic not found: $uuid")
            return
        }
        // Payloads here are stage messages (<= 41 bytes). Log if one would exceed the current
        // ATT limit, since GATT would otherwise split it into a long write.
        Log.i(TAG, "Queueing $label write (${data.size} bytes)")
        queue.addLast(QueueItem.Write(characteristic, data))
        drainQueue()
    }


    private fun drainQueue() {
        if (inFlight != null) return
        val item = queue.removeFirstOrNull() ?: return
        val gatt = this.gatt
        if (gatt == null || !isConnected) {
            queue.clear()
            inFlight = null
            // Report against the characteristic so pending correlation (e.g. an awaited
            // pairing write / subscription) resolves instead of timing out.
            when (item) {
                is QueueItem.Write -> listener.onEvent(BleEvent.WriteDone(item.uuid, BluetoothGatt.GATT_FAILURE))
                is QueueItem.WriteDescriptor -> failSubscription(item)
            }
            return
        }
        Log.i(TAG, "Draining ${item.uuid} (inFlight=${inFlight?.uuid}, connected=${gatt.device?.address}, gatt==this:${gatt === this.gatt})")
        val result = attempt(gatt, item)
        Log.i(TAG, "attempt(${item.uuid}) returned $result (${statusName(result)})")
        if (result == BluetoothStatusCodes.SUCCESS) {
            Log.i(TAG, "GATT request accepted: ${item.uuid} (inFlight=${inFlight?.uuid})")
            inFlight = item
            return
        }
        // Stack refused the request (busy / stack error). Surface it instead of hanging: a few
        // short retries, then fail with the owning characteristic's UUID so the pairing session
        // can retry the handshake instead of getting stuck forever.
        if (item.attempts < MAX_ATTEMPTS) {
            item.attempts++
            Log.w(TAG, "GATT refused ${item.uuid}: ${statusName(result)} (attempt ${item.attempts}/$MAX_ATTEMPTS), retrying")
            queue.addFirst(item)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ drainQueue() }, 250L * item.attempts)
            return
        }
        Log.w(TAG, "GATT rejected request for ${item.uuid}: ${statusName(result)} after $MAX_ATTEMPTS attempts")
        failItem(item)
    }

    private fun failItem(item: QueueItem) {
        queue.clear()
        when (item) {
            is QueueItem.WriteDescriptor -> failSubscription(item)
            is QueueItem.Write -> {
                listener.onEvent(BleEvent.WriteDone(item.uuid, BluetoothGatt.GATT_FAILURE))
                drainQueue()
            }
        }
    }

    private fun failSubscription(item: QueueItem.WriteDescriptor) {
        val charUuid = item.descriptor.characteristic.uuid
        Log.w(TAG, "Subscription failed for $charUuid")
        listener.onEvent(BleEvent.WriteDone(charUuid, BluetoothGatt.GATT_FAILURE))
    }

    private fun attempt(gatt: BluetoothGatt, item: QueueItem): Int = when (item) {
        is QueueItem.Write -> writeCharacteristicCompat(gatt, item.characteristic, item.data)
        is QueueItem.WriteDescriptor -> writeDescriptorCompat(gatt, item.descriptor, item.value)
    }

    private fun writeCharacteristicCompat(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, data: ByteArray): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(c, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            c.value = data
            @Suppress("DEPRECATION")
            if (gatt.writeCharacteristic(c)) BluetoothStatusCodes.SUCCESS else BluetoothStatusCodes.ERROR_UNKNOWN
        }
    }

    private fun writeDescriptorCompat(gatt: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(d, value)
        } else {
            @Suppress("DEPRECATION")
            d.value = value
            @Suppress("DEPRECATION")
            if (gatt.writeDescriptor(d)) BluetoothStatusCodes.SUCCESS else BluetoothStatusCodes.ERROR_UNKNOWN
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
        Log.i(TAG, "onConnectionStateChange status=$status newState=$newState")
        if (status != BluetoothGatt.GATT_SUCCESS) {
            emitError("Connection state change error: status=$status")
            isConnected = false
            queue.clear()
            inFlight = null
            // A failed connect (e.g. 133 GATT_ERROR) leaves the client holding stale state;
            // closing it avoids Android reusing the cached GATT instance on the next attempt.
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt.disconnect()
            } else if (gatt === this.gatt) {
                try { gatt.close() } catch (_: Exception) {}
                this.gatt = null
            }
            return
        }
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                isConnected = true
                listener.onEvent(BleEvent.Connected)
                    if (!gatt.requestMtu(517)) {
                    Log.w(TAG, "requestMtu refused; discovering services with default MTU")
                                discoverServicesOnce(gatt)
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                isConnected = false
                queue.clear()
                inFlight = null
                listener.onEvent(BleEvent.Disconnected)
            }
        }
    }

    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
        Log.i(TAG, "onMtuChanged mtu=$mtu status=$status")
        // Proceed with service discovery whatever the MTU outcome: payloads are <= 41 bytes and
        // a refused MTU exchange must not stall the connection (previously it did).
        if (status == BluetoothGatt.GATT_SUCCESS) {
            listener.onEvent(BleEvent.MtuChanged(mtu))
        } else {
            Log.w(TAG, "MTU request failed: status=$status; continuing with default MTU")
        }
        discoverServicesOnce(gatt)
    }

    private val discoveryWatchdog = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Android occasionally never delivers onServicesDiscovered (e.g. after a refused MTU
     * exchange or a stack hiccup). Re-issue the request once, then tear the link down so the
     * pairing session's reconnect logic can restart cleanly.
     */
    private fun armDiscoveryWatchdog(gatt: BluetoothGatt, retriesLeft: Int) {
        discoveryWatchdog.removeCallbacksAndMessages(null)
        discoveryWatchdog.postDelayed({
            if (this.gatt !== gatt || servicesDiscovered || !isConnected) return@postDelayed
            if (retriesLeft > 0) {
                Log.w(TAG, "onServicesDiscovered did not arrive in time; re-requesting")
                if (gatt.discoverServices()) armDiscoveryWatchdog(gatt, retriesLeft - 1)
                else gatt.disconnect()
            } else {
                Log.w(TAG, "Service discovery stalled; disconnecting")
                gatt.disconnect()
            }
        }, DISCOVERY_TIMEOUT_MS)
    }

    private fun discoverServicesOnce(gatt: BluetoothGatt) {
        if (servicesDiscovered) return
        val ok = gatt.discoverServices()
        if (ok) armDiscoveryWatchdog(gatt, retriesLeft = 1)
        if (!ok) {
            Log.w(TAG, "discoverServices returned false")
            emitError("Service discovery could not be started")
        }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        Log.i(TAG, "onServicesDiscovered status=$status")
        discoveryWatchdog.removeCallbacksAndMessages(null)
        servicesDiscovered = status == BluetoothGatt.GATT_SUCCESS
        if (servicesDiscovered) {
            listener.onEvent(BleEvent.ServicesDiscovered)
        } else {
            emitError("Service discovery failed: status=$status")
        }
    }

    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        Log.i(TAG, "onDescriptorWrite descriptor=${descriptor.uuid} status=$status")
        val item = inFlight
        inFlight = null
        if (item is QueueItem.WriteDescriptor) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                drainQueue()
                if (queue.isEmpty() && item.descriptor.characteristic.uuid == NOT1_UUID) {
                    listener.onEvent(BleEvent.SubscriptionsEnabled)
                }
            } else {
                queue.clear()
                Log.w(TAG, "Descriptor write failed for ${item.descriptor.characteristic.uuid}: status=$status")
                listener.onEvent(BleEvent.WriteDone(item.descriptor.characteristic.uuid, status))
            }
        } else {
            // Stray callback (e.g. after close); keep draining.
            if (status != BluetoothGatt.GATT_SUCCESS) emitError("Descriptor write failed: status=$status")
            drainQueue()
        }
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        Log.i(TAG, "onCharacteristicChanged (API33) ${characteristic.uuid} value=${value.size} bytes")
        handleCharacteristicChanged(characteristic.uuid, value)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ) {
        Log.i(TAG, "onCharacteristicChanged ${characteristic.uuid}")
        @Suppress("DEPRECATION")
        handleCharacteristicChanged(characteristic.uuid, characteristic.value)
    }

    private fun handleCharacteristicChanged(uuid: UUID, value: ByteArray?) {
        when (uuid) {
            PAIR_UUID -> listener.onEvent(BleEvent.PairIndication(value ?: byteArrayOf()))
            NOT1_UUID -> listener.onEvent(BleEvent.Not1Notification(value ?: byteArrayOf()))
        }
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        Log.i(TAG, "onCharacteristicWrite ${characteristic.uuid} status=$status")
        val item = inFlight
        inFlight = null
        if (item is QueueItem.Write && item.uuid == characteristic.uuid) {
            listener.onEvent(BleEvent.WriteDone(characteristic.uuid, status))
            drainQueue()
        } else if (item is QueueItem.Write) {
            // Mismatched callback: report it against the item we actually sent.
            listener.onEvent(BleEvent.WriteDone(item.uuid, BluetoothGatt.GATT_FAILURE))
            drainQueue()
        } else {
            listener.onEvent(BleEvent.WriteDone(characteristic.uuid, status))
        }
    }

    private fun emitError(message: String) {
        Log.e(TAG, "emitError(path=queue-write) $message")
        listener.onEvent(BleEvent.Error(message))
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val DISCOVERY_TIMEOUT_MS = 6_000L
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
