package info.skyblond.nsp.service

import android.annotation.SuppressLint
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import info.skyblond.nsp.data.PairedCamera

/**
 * Watches for a saved camera to be switched on.
 *
 * The camera only advertises while it is powered on, so a BLE scan filtered on Nikon's
 * manufacturer ID (the only OS-level filter allowed to keep running with the screen off) is
 * effectively a "camera turned on" broadcast. Matches the advertised name in application code
 * and reports the current address, since the camera's random BLE address changes between power
 * cycles.
 *
 * Power balance: right after a camera drops (or when the user just opened the app) we scan with
 * [ScanSettings.SCAN_MODE_BALANCED] for a short "hot" window so a half-press wake is noticed
 * within a second or two. If nothing shows up, the watcher downgrades to
 * [ScanSettings.SCAN_MODE_LOW_POWER] for long standby, which still notices the camera but with a
 * much lower duty cycle. While a camera is connected the watcher is stopped entirely.
 *
 * The callback returns true when the owner consumed the advertisement (it starts connecting and
 * the scan should stop). Returning false keeps watching: the camera is in powered-on standby and
 * the owner does not want to wake it right now, so a later half-press (which flips the advertised
 * state back to awake) can still be noticed.
 */
@SuppressLint("MissingPermission")
class CameraAvailabilityScanner(
    private val scanner: BluetoothLeScanner,
    private val settingsRepository: info.skyblond.nsp.data.SettingsRepository,
    private val onFound: (
        camera: PairedCamera,
        result: ScanResult,
        advertisedId: Long?,
        standby: Boolean?
    ) -> Boolean
) {
    private val handler = Handler(Looper.getMainLooper())
    private var callback: ScanCallback? = null
    private var targets: List<PairedCamera> = emptyList()
    private var hot = false
    private var retryAttempt = 0
    private var retryScheduled = false
    private var lastIgnoredStandbyAt = 0L

    val isRunning: Boolean get() = callback != null

    private val downgradeRunnable = Runnable {
        if (callback != null && hot) {
            Log.d(TAG, "Availability scan downgrading to low power")
            startInternal(targets, hot = false)
        }
    }

    private val retryRunnable = Runnable {
        retryScheduled = false
        if (targets.isNotEmpty() && callback == null) {
            startInternal(targets, hot)
        }
    }

    /**
     * @param hot true for a short faster scan window (recently active camera / app start),
     *            false to use the low-power standby scan directly.
     */
    fun start(cameras: List<PairedCamera>, hot: Boolean = false) {
        if (cameras.isEmpty()) {
            stop()
            return
        }
        targets = cameras
        this.hot = hot
        retryAttempt = 0
        lastIgnoredStandbyAt = 0L
        handler.removeCallbacks(retryRunnable)
        retryScheduled = false
        startInternal(cameras, hot)
    }

    private fun startInternal(cameras: List<PairedCamera>, hot: Boolean) {
        if (cameras.isEmpty()) return
        handler.removeCallbacks(downgradeRunnable)
        stopScanOnly()
        this.hot = hot
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result ?: return
                if (result.isConnectable.not() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) return
                val name = result.device.name ?: result.scanRecord?.deviceName
                val advertisedId = BleHelpers.extractAdvertisedDeviceId(result.scanRecord)
                val standby = BleHelpers.extractCameraStandby(result.scanRecord)
                val fixedId = settingsRepository.fixedDeviceId()
                val match = targets.firstOrNull { BleHelpers.matchesSavedCamera(name, advertisedId, it, fixedId) }
                if (match == null) return
                // While we intentionally leave a sleeping camera alone it keeps advertising;
                // don't poke the owner on every advertisement, only every so often.
                if (standby == true) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastIgnoredStandbyAt < STANDBY_NOTICE_INTERVAL_MS) return
                    lastIgnoredStandbyAt = now
                }
                Log.d(
                    TAG,
                    "Camera '${match.name}' is advertising at ${result.device.address} " +
                        "(hot=$hot, standby=$standby, rssi=${result.rssi}, " +
                        "manufacturer=[${BleHelpers.formatManufacturerData(result.scanRecord)}])"
                )
                if (onFound(match, result, advertisedId, standby)) {
                    stop()
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Availability scan failed: $errorCode")
                if (callback === this) callback = null
                scheduleRetry(errorCode)
            }
        }
        val filter = ScanFilter.Builder()
            .setManufacturerData(0x0399, byteArrayOf(0), byteArrayOf(0))
            .build()
        val scanSettings = ScanSettings.Builder()
            .setScanMode(
                if (hot) ScanSettings.SCAN_MODE_BALANCED
                else ScanSettings.SCAN_MODE_LOW_POWER
            )
            .build()
        try {
            scanner.startScan(listOf(filter), scanSettings, cb)
            callback = cb
            retryAttempt = 0
            Log.d(TAG, "Watching for ${cameras.size} camera(s) to power on (hot=$hot)")
            if (hot) {
                handler.postDelayed(downgradeRunnable, HOT_WINDOW_MS)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start availability scan: ${e.message}")
            callback = null
            scheduleRetry(-1)
        }
    }

    private fun scheduleRetry(errorCode: Int) {
        if (targets.isEmpty() || retryScheduled) return
        retryScheduled = true
        retryAttempt++
        // Error 6 = SCAN_FAILED_SCANNING_TOO_FREQUENTLY: the platform wants a longer pause.
        val delayMs = when {
            errorCode == SCAN_FAILED_TOO_FREQUENT -> 30_000L
            else -> (5_000L shl (retryAttempt - 1).coerceIn(0, 4)).coerceAtMost(60_000L)
        }
        Log.d(TAG, "Retrying availability scan in ${delayMs}ms")
        handler.postDelayed(retryRunnable, delayMs)
    }

    private fun stopScanOnly() {
        handler.removeCallbacks(downgradeRunnable)
        val cb = callback ?: return
        callback = null
        try {
            scanner.stopScan(cb)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        handler.removeCallbacks(downgradeRunnable)
        handler.removeCallbacks(retryRunnable)
        retryScheduled = false
        stopScanOnly()
        targets = emptyList()
    }

    companion object {
        private const val TAG = "CameraAvailability"
        private const val HOT_WINDOW_MS = 2 * 60_000L
        private const val STANDBY_NOTICE_INTERVAL_MS = 10_000L
        private const val SCAN_FAILED_TOO_FREQUENT = 6
    }
}
