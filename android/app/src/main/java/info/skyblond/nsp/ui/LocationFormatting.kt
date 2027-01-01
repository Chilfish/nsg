package info.skyblond.nsp.ui

import java.util.Locale
import kotlin.math.abs

/** Formats an absolute coordinate with six decimals, independent of the device locale. */
internal fun formatCoordinateDegrees(value: Double): String =
    String.format(Locale.ROOT, "%.6f", abs(value))

internal fun isValidLatitude(value: Double?): Boolean =
    value != null && value.isFinite() && value in -90.0..90.0

internal fun isValidLongitude(value: Double?): Boolean =
    value != null && value.isFinite() && value in -180.0..180.0

internal fun isValidAccuracy(meters: Float?): Boolean =
    meters != null && meters.isFinite() && meters >= 0f

internal fun isValidAltitude(meters: Double?): Boolean =
    meters != null && meters.isFinite()
