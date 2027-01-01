package info.skyblond.nsp.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Builds the 10-byte TIME payload written to the Nikon TIME characteristic (0x2006)
 * so the camera clock follows the phone. The timestamp is UTC; the timezone offset
 * is sent separately.
 */
object TimePayloadGenerator {

    const val SIZE = 10

    fun build(now: ZonedDateTime): ByteArray {
        val utc = now.withZoneSameInstant(ZoneOffset.UTC)
        val totalOffsetSeconds = now.offset.totalSeconds
        val offsetMinutes = totalOffsetSeconds / 60
        val buffer = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(utc.year.toShort())
        buffer.put(utc.monthValue.toByte())
        buffer.put(utc.dayOfMonth.toByte())
        buffer.put(utc.hour.toByte())
        buffer.put(utc.minute.toByte())
        buffer.put(utc.second.toByte())
        // DST offset: whether the zone is currently observing daylight saving time.
        buffer.put(if (now.zone.rules.isDaylightSavings(now.toInstant())) 1 else 0)
        buffer.put((offsetMinutes / 60).toByte())
        buffer.put((offsetMinutes % 60).toByte())
        return buffer.array()
    }

    fun build(epochMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): ByteArray =
        build(ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(epochMillis), zone))
}
