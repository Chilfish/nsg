package info.skyblond.nsp.location

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 WGS-84 to GCJ-02 math adapted from https://github.com/wandergis/coordtransform
 and ported from ios/NSG/Location/GCJ02CoordinateConverter.swift.

 The MIT License (MIT)
 Copyright (c) 2015 记忆的残骸

 Permission is hereby granted, free of charge, to any person obtaining a copy
 of this software and associated documentation files (the "Software"), to deal
 in the Software without restriction, including without limitation the rights
 to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 copies of the Software, and to permit persons to whom the Software is
 furnished to do so, subject to the following conditions:

 The above copyright notice and this permission notice shall be included in all
 copies or substantial portions of the Software.

 THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 SOFTWARE.
 */

/**
 * An approximate, offline conversion for map presentation only.
 *
 * Use the converted coordinates for the map marker and camera centre when a GCJ-02 map source
 * (for example AMap in mainland China) is selected. Never feed them into the numeric coordinate
 * UI or the Nikon GEO payload: the camera expects WGS-84 coordinates.
 */
object GCJ02CoordinateConverter {

    data class Coordinate(
        val latitude: Double,
        val longitude: Double
    )

    /**
     * Converts a WGS-84 coordinate to GCJ-02, or returns it unchanged outside the transform's
     * applicability rectangle. Returns `null` for non-finite or out-of-range coordinates.
     */
    fun fromWgs84(latitude: Double, longitude: Double): Coordinate? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null

        // These conventional applicability bounds are a coarse rectangle, not a
        // country boundary or a way to detect the current map provider.
        if (longitude <= 73.66 || longitude >= 135.05 ||
            latitude <= 3.86 || latitude >= 53.55
        ) {
            return Coordinate(latitude, longitude)
        }

        val semiMajorAxis = 6_378_245.0
        val eccentricitySquared = 0.00669342162296594323
        val x = longitude - 105.0
        val y = latitude - 35.0
        val radians = latitude * PI / 180.0
        val sinLatitude = sin(radians)
        val magic = 1.0 - eccentricitySquared * sinLatitude * sinLatitude
        val sqrtMagic = sqrt(magic)
        val latitudeDelta = latitudeOffset(x, y) * 180.0 /
            (semiMajorAxis * (1.0 - eccentricitySquared) / (magic * sqrtMagic) * PI)
        val longitudeDelta = longitudeOffset(x, y) * 180.0 /
            (semiMajorAxis / sqrtMagic * cos(radians) * PI)

        return Coordinate(
            latitude = latitude + latitudeDelta,
            longitude = longitude + longitudeDelta
        )
    }

    private fun latitudeOffset(x: Double, y: Double): Double {
        var offset = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        offset += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        offset += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        offset += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return offset
    }

    private fun longitudeOffset(x: Double, y: Double): Double {
        var offset = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        offset += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        offset += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        offset += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return offset
    }
}
