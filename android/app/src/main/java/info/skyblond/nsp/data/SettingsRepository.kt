package info.skyblond.nsp.data

import android.content.Context
import android.content.SharedPreferences
import info.skyblond.nsp.map.MapSettings
import info.skyblond.nsp.map.MapSettingsStore
import info.skyblond.nsp.map.MapSource

/**
 * Lightweight persistence for paired cameras. Stores a JSON string per camera.
 */
class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mapSettings = MapSettings(SharedPreferencesMapSettingsStore(prefs))

    fun loadSavedCameras(): List<PairedCamera> {
        return prefs.getStringSet(KEY_CAMERAS, emptySet())?.map {
            PairedCamera.fromJson(it)
        }?.sortedBy { it.name } ?: emptyList()
    }

    fun setLastUsedCamera(name: String) {
        prefs.edit().putString(KEY_LAST_USED, name).apply()
    }

    fun lastUsedCamera(): PairedCamera? {
        val name = prefs.getString(KEY_LAST_USED, null) ?: return null
        return loadSavedCameras().firstOrNull { it.name == name }
    }

    /** Camera name auto-connected at startup; null if none is set. */
    fun defaultConnectCameraName(): String? =
        prefs.getString(KEY_DEFAULT_CONNECT, null)?.takeIf { it.isNotBlank() }

    fun setDefaultConnectCameraName(name: String?) {
        prefs.edit()
            .putString(KEY_DEFAULT_CONNECT, name?.takeIf { it.isNotBlank() })
            .apply()
    }

    fun clearLastUsedCamera() {
        prefs.edit().remove(KEY_LAST_USED).apply()
    }
    fun saveCamera(camera: PairedCamera) {
        val current = loadSavedCameras().toMutableList()
        // The camera name is the stable identifier; the BLE address is random and changes
        // between sessions, so replace any existing entry with the same name.
        current.removeAll { it.name == camera.name }
        current.add(camera)
        setLastUsedCamera(camera.name)
        // A successful pairing ends the "start from scratch" state left by explicit removals.
        prefs.edit().remove(KEY_AUTO_RECOVERY_BLOCKED).apply()
        store(current)
    }

    /**
     * Update only the user-visible nickname of the saved camera with [cameraName]. The camera
     * name stays the lookup key; pass null or blank to fall back to the advertised name.
     */
    fun updateCameraAlias(cameraName: String, alias: String?): PairedCamera? {
        val current = loadSavedCameras().toMutableList()
        val index = current.indexOfFirst { it.name == cameraName }
        if (index < 0) return null
        val updated = current[index].copy(alias = PairedCamera.normalizeAlias(alias))
        if (updated != current[index]) {
            current[index] = updated
            store(current)
        }
        return updated
    }

    /**
     * Optional controller name used to disguise this app as another SnapBridge
     * device on the camera. Leave null/blank to use the default name.
     * The camera identifies a paired controller by the 32-byte ASCII name written
     * to the ID characteristic; using the same name as SnapBridge lets the camera
     * treat this app as the same device, so switching apps no longer requires
     * deleting the pairing record on both sides.
     */
    fun spoofControllerName(): String? =
        prefs.getString(KEY_SPOOF_NAME, null)?.takeIf { it.isNotBlank() }

    fun setSpoofControllerName(name: String?) {
        prefs.edit()
            .putString(KEY_SPOOF_NAME, name?.takeIf { it.isNotBlank() })
            .remove(KEY_SPOOF_ADAPTER)
            .apply()
    }

    /** Adapter address the stored controller name was generated for (null if unknown/manual). */
    fun spoofControllerAddress(): String? = prefs.getString(KEY_SPOOF_ADAPTER, null)

    fun setSpoofControllerName(name: String?, adapterAddress: String?) {
        prefs.edit()
            .putString(KEY_SPOOF_NAME, name?.takeIf { it.isNotBlank() })
            .putString(KEY_SPOOF_ADAPTER, adapterAddress?.takeIf { it.isNotBlank() })
            .apply()
    }

    /**
     * Optional fixed controller identity (SnapBridge-compatible).
     * Accepts 8 hex digits (device ID only) or 16 hex digits (device + nonce).
     * When set, this identity is used for all connections instead of the
     * camera-advertised or saved ID, so the camera treats this app as the same
     * device as SnapBridge.
     */
    fun fixedIdentity(): FixedIdentity? {
        val raw = prefs.getString(KEY_FIXED_DEVICE_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val hex = raw.removePrefix("0x").removePrefix("0X")
        if (hex.length == 8) {
            // Same byte-order semantics as the 16-hex form below: the hex string spells
            // out the wire bytes in the order the camera advertises them (e.g. 445D4B24),
            // so reverse the bytes to get the little-endian uint32 stored on the wire.
            val dev = reverseHex(hex).toLongOrNull(16)?.and(0xFFFFFFFFL) ?: return null
            return FixedIdentity(dev, null)
        }
        if (hex.length == 16) {
            // The 16 hex digits spell out the 8-byte DeviceID byte array in the same order
            // the camera advertises it (e.g. 445D4B24...). Our uint32 fields are stored
            // little-endian on the wire, so reverse each 4-byte half to reproduce those
            // bytes exactly.
            val dev = reverseHex(hex.substring(0, 8)).toLongOrNull(16)?.and(0xFFFFFFFFL) ?: return null
            val nonce = reverseHex(hex.substring(8, 16)).toLongOrNull(16)?.and(0xFFFFFFFFL) ?: return null
            return FixedIdentity(dev, nonce)
        }
        return null
    }

    private fun reverseHex(h: String): String = h.chunked(2).reversed().joinToString("")

    fun fixedDeviceId(): Long? = fixedIdentity()?.device

    fun fixedDeviceIdRaw(): String? =
        prefs.getString(KEY_FIXED_DEVICE_ID, null)?.takeIf { it.isNotBlank() }

    fun setFixedDeviceId(hex: String?) {
        prefs.edit()
            .putString(KEY_FIXED_DEVICE_ID, hex?.takeIf { it.isNotBlank() })
            .apply()
    }

    fun removeCamera(camera: PairedCamera) {
        val current = loadSavedCameras().toMutableList()
        current.removeAll { it.name == camera.name }
        if (defaultConnectCameraName() == camera.name) {
            setDefaultConnectCameraName(null)
        }
        if (lastUsedCamera()?.name == camera.name) {
            clearLastUsedCamera()
        }
        store(current)
        // Forgetting the last camera is intentional: don't let the post-reinstall recovery scan
        // silently bring it back until the user pairs something again.
        if (current.isEmpty()) {
            prefs.edit().putBoolean(KEY_AUTO_RECOVERY_BLOCKED, true).apply()
        }
    }

    /**
     * True after the user explicitly cleared/forgot all pairings. A reinstall wipes the
     * preferences, which deliberately resets this flag and enables automatic recovery.
     */
    fun isAutoRecoveryBlocked(): Boolean = prefs.getBoolean(KEY_AUTO_RECOVERY_BLOCKED, false)

    /** Prevent the post-reinstall recovery scan from resurrecting explicitly removed records. */
    fun blockAutoRecovery() {
        prefs.edit().putBoolean(KEY_AUTO_RECOVERY_BLOCKED, true).apply()
    }

    fun clearSpoofControllerName() {
        prefs.edit()
            .remove(KEY_SPOOF_NAME)
            .remove(KEY_SPOOF_ADAPTER)
            .apply()
    }

    /** Independent GPS switch; location acquisition runs while this is on, camera or not. */
    fun gpsEnabled(): Boolean = prefs.getBoolean(KEY_GPS_ENABLED, true)

    fun setGpsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GPS_ENABLED, enabled).apply()
    }

    /** Auto-connect to the saved camera as soon as it is switched on. */
    fun autoConnectEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_CONNECT, true)

    fun setAutoConnectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CONNECT, enabled).apply()
    }

    /** Push the phone clock to the camera on every connection. */
    fun syncClockEnabled(): Boolean = prefs.getBoolean(KEY_SYNC_CLOCK, true)

    fun setSyncClockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYNC_CLOCK, enabled).apply()
    }

    /** User-chosen location refresh cadence while the camera is connected. */
    fun locationRefreshMode(): LocationRefreshMode =
        LocationRefreshMode.fromStorage(prefs.getString(KEY_LOCATION_REFRESH, null))

    fun setLocationRefreshMode(mode: LocationRefreshMode) {
        prefs.edit().putString(KEY_LOCATION_REFRESH, mode.storageValue).apply()
    }

    /** Maximum horizontal accuracy accepted for a location fix sent to the camera. */
    fun locationAccuracy(): LocationAccuracy =
        LocationAccuracy.fromMeters(prefs.getInt(KEY_LOCATION_ACCURACY, LocationAccuracy.DEFAULT.meters))

    fun setLocationAccuracy(accuracy: LocationAccuracy) {
        prefs.edit().putInt(KEY_LOCATION_ACCURACY, accuracy.meters).apply()
    }

    /** Whether the Home map preview card is shown; also gates map tile requests. */
    fun mapPreviewEnabled(): Boolean = mapSettings.previewEnabled()

    fun setMapPreviewEnabled(enabled: Boolean) {
        mapSettings.setPreviewEnabled(enabled)
    }

    /** Selected map source, or the region default when the user has not chosen one. */
    fun mapSource(): MapSource = mapSettings.source()

    fun setMapSource(source: MapSource) {
        mapSettings.setSource(source)
    }

    /** Whether map surfaces are covered by the privacy mask for screenshot sharing. */
    fun mapPrivacyMaskEnabled(): Boolean = mapSettings.privacyMaskEnabled()

    fun setMapPrivacyMaskEnabled(enabled: Boolean) {
        mapSettings.setPrivacyMaskEnabled(enabled)
    }

    /** Last manual update check result, stored opaquely by UpdateCenter. */
    fun lastUpdateCheck(): String? = prefs.getString(KEY_UPDATE_LAST_CHECK, null)

    fun setLastUpdateCheck(value: String?) {
        prefs.edit()
            .apply {
                if (value == null) remove(KEY_UPDATE_LAST_CHECK) else putString(KEY_UPDATE_LAST_CHECK, value)
            }
            .apply()
    }

    private fun store(cameras: List<PairedCamera>) {
        prefs.edit()
            .putStringSet(KEY_CAMERAS, cameras.map { it.toJson() }.toSet())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "nsg_camera_prefs"
        private const val KEY_CAMERAS = "paired_cameras"
        private const val KEY_LAST_USED = "last_used_camera"
        private const val KEY_DEFAULT_CONNECT = "default_connect_camera"
        private const val KEY_GPS_ENABLED = "gps_enabled"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_SYNC_CLOCK = "sync_clock"
        private const val KEY_LOCATION_REFRESH = "location_refresh_mode"
        private const val KEY_LOCATION_ACCURACY = "location_accuracy_meters"
        private const val KEY_SPOOF_NAME = "spoof_controller_name"
        private const val KEY_FIXED_DEVICE_ID = "fixed_device_id"
        private const val KEY_SPOOF_ADAPTER = "spoof_controller_adapter"
        private const val KEY_AUTO_RECOVERY_BLOCKED = "auto_recovery_blocked"
        private const val KEY_UPDATE_LAST_CHECK = "update_last_check"
    }
}

/** Fixed controller identity: [device] (4 bytes) and optional [nonce] (4 bytes). */
data class FixedIdentity(val device: Long, val nonce: Long?)

private class SharedPreferencesMapSettingsStore(
    private val prefs: SharedPreferences
) : MapSettingsStore {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}
