package info.skyblond.nsp.map

import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSourceTest {

    @Test
    fun builtInSourcesCoverAllThreeProvidersKeylessly() {
        assertEquals(3, MapSources.all.size)
        assertEquals(
            listOf(MapSources.OPENFREEMAP_ID, MapSources.AMAP_ID, MapSources.GOOGLE_ID),
            MapSources.all.map { it.id }
        )
        assertEquals(MapSources.all.map { it.id }.distinct(), MapSources.all.map { it.id })

        assertEquals(MapCoordinateSystem.Wgs84, MapSources.OpenFreeMap.coordinateSystem)
        assertEquals(MapCoordinateSystem.Gcj02, MapSources.AMap.coordinateSystem)
        assertEquals(MapCoordinateSystem.Wgs84, MapSources.Google.coordinateSystem)

        assertTrue(MapSources.OpenFreeMap.isVector)
        assertFalse(MapSources.AMap.isVector)
        assertFalse(MapSources.Google.isVector)

        // Every source carries an attribution and never embeds an API key.
        MapSources.all.forEach { source ->
            assertTrue(source.attribution.isNotBlank())
            val endpoints = listOfNotNull(source.styleUrl) + source.tileUrlTemplates
            assertTrue(endpoints.isNotEmpty())
            endpoints.forEach { url ->
                assertTrue("$url should be https", url.startsWith("https://"))
                assertFalse("$url should not contain a key parameter", url.contains("key=", ignoreCase = true))
            }
        }
        assertTrue(MapSources.AMap.tileUrlTemplates.all { it.contains("{x}") && it.contains("{y}") && it.contains("{z}") })
        assertTrue(MapSources.Google.tileUrlTemplates.all { it.contains("{x}") && it.contains("{y}") && it.contains("{z}") })
    }

    @Test
    fun byIdResolvesKnownIdsAndRejectsUnknownOnes() {
        MapSources.all.forEach { source ->
            assertEquals(source, MapSources.byId(source.id))
        }
        assertEquals(null, MapSources.byId(null))
        assertEquals(null, MapSources.byId(""))
        assertEquals(null, MapSources.byId("unknown"))
    }

    @Test
    fun defaultSourceUsesAmapForMainlandChinaLocale() {
        assertEquals(
            MapSources.AMap,
            MapSourceDefaults.defaultSource(Locale.forLanguageTag("zh-CN"), ZoneId.of("UTC"))
        )
        assertEquals(
            MapSources.AMap,
            MapSourceDefaults.defaultSource(Locale.forLanguageTag("en-CN"), ZoneId.of("America/New_York"))
        )
    }

    @Test
    fun defaultSourceUsesOpenFreeMapElsewhere() {
        listOf(Locale.US, Locale.UK, Locale.JAPAN, Locale.forLanguageTag("zh-TW"), Locale.ROOT).forEach { locale ->
            assertEquals(
                MapSources.OpenFreeMap,
                MapSourceDefaults.defaultSource(locale, ZoneId.of("Europe/London"))
            )
        }
    }

    @Test
    fun defaultSourceFallsBackToChinaTimeZoneWhenLocaleHasNoCountry() {
        listOf("Asia/Shanghai", "Asia/Chongqing", "Asia/Harbin", "Asia/Urumqi").forEach { zone ->
            assertEquals(
                MapSources.AMap,
                MapSourceDefaults.defaultSource(Locale.ROOT, ZoneId.of(zone))
            )
        }
        assertEquals(
            MapSources.OpenFreeMap,
            MapSourceDefaults.defaultSource(Locale.ROOT, ZoneId.of("Asia/Tokyo"))
        )
        assertEquals(
            MapSources.OpenFreeMap,
            MapSourceDefaults.defaultSource(Locale.ROOT, ZoneId.of("America/Los_Angeles"))
        )
    }

    @Test
    fun countryCodeTakesPriorityOverTimeZone() {
        assertEquals(MapSources.OpenFreeMap, MapSourceDefaults.defaultSource("US", "Asia/Shanghai"))
        assertEquals(MapSources.AMap, MapSourceDefaults.defaultSource("cn", "UTC"))
        assertEquals(MapSources.AMap, MapSourceDefaults.defaultSource("", "Asia/Shanghai"))
        assertEquals(MapSources.OpenFreeMap, MapSourceDefaults.defaultSource(null, "UTC"))
    }
}
