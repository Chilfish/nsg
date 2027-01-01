package info.skyblond.nsp.map

import java.util.Locale
import java.time.ZoneId

/** Coordinate system used by map tiles. Never used for the numeric UI or Nikon GEO payloads. */
enum class MapCoordinateSystem { Wgs84, Gcj02 }

/**
 * One keyless map provider. Vector sources only need a style URL; raster sources list tile
 * URL templates (`{x}`, `{y}`, `{z}`) rendered in a single raster layer.
 */
data class MapSource(
    val id: String,
    val label: String,
    val coordinateSystem: MapCoordinateSystem,
    val attribution: String,
    val styleUrl: String? = null,
    val tileUrlTemplates: List<String> = emptyList(),
    val tileSize: Int = DEFAULT_RASTER_TILE_SIZE,
    val minZoom: Double = 0.0,
    val maxZoom: Double = 19.0
) {
    init {
        require((styleUrl != null) != tileUrlTemplates.isNotEmpty()) {
            "MapSource $id needs either a style URL or raster tile templates"
        }
    }

    val isVector: Boolean get() = styleUrl != null

    companion object {
        const val DEFAULT_RASTER_TILE_SIZE = 256
    }
}

/**
 * Built-in keyless sources. The AMap and Google tile URLs are the vendors' public CDN endpoints,
 * not their official SDKs; official SDK adapters can be added behind the same model later.
 */
object MapSources {
    const val OPENFREEMAP_ID = "openfreemap"
    const val AMAP_ID = "amap"
    const val GOOGLE_ID = "google"

    val OpenFreeMap = MapSource(
        id = OPENFREEMAP_ID,
        label = "OpenFreeMap",
        coordinateSystem = MapCoordinateSystem.Wgs84,
        attribution = "© OpenFreeMap © OpenStreetMap contributors",
        styleUrl = "https://tiles.openfreemap.org/styles/liberty",
        minZoom = 0.0,
        maxZoom = 19.0
    )

    val AMap = MapSource(
        id = AMAP_ID,
        label = "AMap",
        coordinateSystem = MapCoordinateSystem.Gcj02,
        attribution = "© AMap (AutoNavi)",
        tileUrlTemplates = listOf(
            "https://wprd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&style=7&x={x}&y={y}&z={z}",
            "https://wprd02.is.autonavi.com/appmaptile?lang=zh_cn&size=1&style=7&x={x}&y={y}&z={z}",
            "https://wprd03.is.autonavi.com/appmaptile?lang=zh_cn&size=1&style=7&x={x}&y={y}&z={z}",
            "https://wprd04.is.autonavi.com/appmaptile?lang=zh_cn&size=1&style=7&x={x}&y={y}&z={z}"
        ),
        minZoom = 2.0,
        maxZoom = 18.0
    )

    val Google = MapSource(
        id = GOOGLE_ID,
        label = "Google",
        coordinateSystem = MapCoordinateSystem.Wgs84,
        attribution = "© Google",
        tileUrlTemplates = listOf(
            "https://mt0.google.com/vt/lyrs=m&x={x}&y={y}&z={z}",
            "https://mt1.google.com/vt/lyrs=m&x={x}&y={y}&z={z}",
            "https://mt2.google.com/vt/lyrs=m&x={x}&y={y}&z={z}",
            "https://mt3.google.com/vt/lyrs=m&x={x}&y={y}&z={z}"
        ),
        minZoom = 1.0,
        maxZoom = 20.0
    )

    val all: List<MapSource> = listOf(OpenFreeMap, AMap, Google)

    fun byId(id: String?): MapSource? = all.firstOrNull { it.id == id }
}

/**
 * Picks the initial map source from the device region. Mainland China locales use AMap; when the
 * locale has no country code, a mainland time zone is the fallback signal. The user override in
 * Settings always wins over this default.
 */
object MapSourceDefaults {
    private val chinaTimeZones = setOf(
        "Asia/Shanghai",
        "Asia/Chongqing",
        "Asia/Harbin",
        "Asia/Urumqi"
    )

    fun defaultSource(
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MapSource = defaultSource(locale.country, zoneId.id)

    fun defaultSource(localeCountry: String?, timeZoneId: String?): MapSource {
        if (localeCountry.equals("CN", ignoreCase = true)) return MapSources.AMap
        if (localeCountry.isNullOrBlank() && timeZoneId in chinaTimeZones) return MapSources.AMap
        return MapSources.OpenFreeMap
    }
}
