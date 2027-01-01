package info.skyblond.nsp

import info.skyblond.nsp.ble.GeoPayloadGenerator
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class GeoPayloadGeneratorTest {

    @Test
    fun embeddedTimeIsEncodedAsUtc() {
        val local = ZonedDateTime.of(2026, 7, 15, 20, 34, 56, 0, ZoneOffset.ofHours(8))
        val payload = GeoPayloadGenerator.build(
            latitude = 12.3456,
            longitude = 123.4567,
            altitude = 10.0,
            timestamp = local
        )
        assertEquals(41, payload.size)
        val buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2026, buffer.getShort(16).toInt())
        assertEquals(7, payload[18].toInt())
        assertEquals(15, payload[19].toInt())
        assertEquals(12, payload[20].toInt()) // 20:34 +08:00 == 12:34 UTC
        assertEquals(34, payload[21].toInt())
        assertEquals(56, payload[22].toInt())
    }
}
