package info.skyblond.nsp

import info.skyblond.nsp.ble.TimePayloadGenerator
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class TimePayloadGeneratorTest {

    @Test
    fun payloadIs10BytesAndUtcBased() {
        val local = ZonedDateTime.of(2026, 7, 15, 20, 34, 56, 0, ZoneOffset.ofHours(8))
        val payload = TimePayloadGenerator.build(local)
        assertEquals(10, payload.size)
        val buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2026, buffer.getShort(0).toInt())
        assertEquals(7, payload[2].toInt())
        assertEquals(15, payload[3].toInt())
        assertEquals(12, payload[4].toInt()) // 20:34 +08:00 == 12:34 UTC
        assertEquals(34, payload[5].toInt())
        assertEquals(56, payload[6].toInt())
        assertEquals(0, payload[7].toInt()) // no DST in UTC+8
        assertEquals(8, payload[8].toInt())
        assertEquals(0, payload[9].toInt())
    }

    @Test
    fun negativeOffsetWithMinutes() {
        val local = ZonedDateTime.of(2026, 1, 2, 3, 4, 5, 0, ZoneOffset.ofHoursMinutes(-5, -30))
        val payload = TimePayloadGenerator.build(local)
        assertEquals(8, payload[4].toInt()) // 03:04 -05:30 == 08:34 UTC
        assertEquals(34, payload[5].toInt())
        assertEquals((-5).toByte(), payload[8])
        assertEquals((-30).toByte(), payload[9])
    }

    @Test
    fun daylightSavingFlagSet() {
        val summer = ZonedDateTime.of(2026, 7, 1, 12, 0, 0, 0, ZoneId.of("Europe/Berlin"))
        val payload = TimePayloadGenerator.build(summer)
        assertEquals(1, payload[7].toInt())
        assertEquals(2, payload[8].toInt())
    }
}
