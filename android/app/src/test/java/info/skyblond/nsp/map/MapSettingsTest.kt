package info.skyblond.nsp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeMapSettingsStore : MapSettingsStore {
    val booleans = mutableMapOf<String, Boolean>()
    val strings = mutableMapOf<String, String?>()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        booleans[key] ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        booleans[key] = value
    }

    override fun getString(key: String): String? = strings[key]

    override fun putString(key: String, value: String?) {
        strings[key] = value
    }
}

class MapSettingsTest {

    @Test
    fun previewIsEnabledByDefaultAndPersistsBothStates() {
        val store = FakeMapSettingsStore()
        val settings = MapSettings(store, defaultSource = { MapSources.OpenFreeMap })
        assertTrue(settings.previewEnabled())

        settings.setPreviewEnabled(false)
        assertFalse(settings.previewEnabled())
        assertTrue(store.booleans[MapSettings.KEY_PREVIEW_ENABLED] == false)

        val reloaded = MapSettings(store, defaultSource = { MapSources.OpenFreeMap })
        assertFalse(reloaded.previewEnabled())

        reloaded.setPreviewEnabled(true)
        assertTrue(MapSettings(store, defaultSource = { MapSources.OpenFreeMap }).previewEnabled())
    }

    @Test
    fun sourceUsesRegionDefaultUntilUserOverridesAndOverridePersists() {
        val store = FakeMapSettingsStore()
        val fresh = MapSettings(store, defaultSource = { MapSources.AMap })
        assertEquals(MapSources.AMap, fresh.source())

        fresh.setSource(MapSources.Google)
        assertEquals("google", store.strings[MapSettings.KEY_SOURCE])

        val reloaded = MapSettings(store, defaultSource = { MapSources.AMap })
        assertEquals(MapSources.Google, reloaded.source())

        reloaded.setSource(MapSources.OpenFreeMap)
        assertEquals(
            MapSources.OpenFreeMap,
            MapSettings(store, defaultSource = { MapSources.AMap }).source()
        )
    }

    @Test
    fun unknownStoredSourceFallsBackToDefault() {
        val store = FakeMapSettingsStore()
        store.putString(MapSettings.KEY_SOURCE, "retired-source")
        val settings = MapSettings(store, defaultSource = { MapSources.Google })
        assertEquals(MapSources.Google, settings.source())
    }

    @Test
    fun clearSourceOverrideReturnsToRegionDefault() {
        val store = FakeMapSettingsStore()
        val settings = MapSettings(store, defaultSource = { MapSources.AMap })
        settings.setSource(MapSources.Google)
        assertEquals(MapSources.Google, settings.source())

        settings.clearSourceOverride()
        assertEquals(null, store.strings[MapSettings.KEY_SOURCE])
        assertEquals(MapSources.AMap, settings.source())
    }

    @Test
    fun previewAndSourcePersistIndependently() {
        val store = FakeMapSettingsStore()
        val settings = MapSettings(store, defaultSource = { MapSources.OpenFreeMap })
        settings.setPreviewEnabled(false)
        settings.setSource(MapSources.AMap)

        val reloaded = MapSettings(store, defaultSource = { MapSources.OpenFreeMap })
        assertFalse(reloaded.previewEnabled())
        assertEquals(MapSources.AMap, reloaded.source())
    }

    @Test
    fun privacyMaskIsOffByDefaultAndPersistsBothStates() {
        val store = FakeMapSettingsStore()
        val settings = MapSettings(store, defaultSource = { MapSources.OpenFreeMap })
        assertFalse(settings.privacyMaskEnabled())

        settings.setPrivacyMaskEnabled(true)
        assertTrue(store.booleans[MapSettings.KEY_PRIVACY_MASK] == true)
        assertTrue(MapSettings(store, defaultSource = { MapSources.OpenFreeMap }).privacyMaskEnabled())

        settings.setPrivacyMaskEnabled(false)
        assertFalse(MapSettings(store, defaultSource = { MapSources.OpenFreeMap }).privacyMaskEnabled())
    }
}
