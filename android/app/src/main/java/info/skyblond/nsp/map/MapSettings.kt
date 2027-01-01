package info.skyblond.nsp.map

/** Minimal key-value persistence contract so map settings are testable without Android. */
interface MapSettingsStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

/**
 * Map preview toggle and source selection. A stored source id is the user override; when absent
 * or unknown, the region default applies. The preview is on by default.
 */
class MapSettings(
    private val store: MapSettingsStore,
    private val defaultSource: () -> MapSource = { MapSourceDefaults.defaultSource() }
) {
    fun previewEnabled(): Boolean = store.getBoolean(KEY_PREVIEW_ENABLED, true)

    fun setPreviewEnabled(enabled: Boolean) {
        store.putBoolean(KEY_PREVIEW_ENABLED, enabled)
    }

    /**
     * Privacy mask for the map surfaces: covers the real map with an opaque frosted placeholder
     * so a screenshot does not reveal the current location. Off by default.
     */
    fun privacyMaskEnabled(): Boolean = store.getBoolean(KEY_PRIVACY_MASK, false)

    fun setPrivacyMaskEnabled(enabled: Boolean) {
        store.putBoolean(KEY_PRIVACY_MASK, enabled)
    }

    fun source(): MapSource = MapSources.byId(store.getString(KEY_SOURCE)) ?: defaultSource()

    fun setSource(source: MapSource) {
        store.putString(KEY_SOURCE, source.id)
    }

    fun clearSourceOverride() {
        store.putString(KEY_SOURCE, null)
    }

    companion object {
        const val KEY_PREVIEW_ENABLED = "map_preview_enabled"
        const val KEY_SOURCE = "map_source_id"
        const val KEY_PRIVACY_MASK = "map_privacy_mask"
    }
}
