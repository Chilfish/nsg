package info.skyblond.nsp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairedCameraTest {
    @Test
    fun jsonRoundTripKeepsClassicAddress() {
        val camera = PairedCamera(
            name = "Z_30_0000001",
            address = "AA:BB:CC:DD:EE:01",
            addressType = 2,
            device = 0x12345678L,
            nonce = 0x09080706L,
            controllerName = "Android_24117RK2CC_7936",
            classicAddress = "AA:BB:CC:DD:EE:02"
        )
        assertEquals(camera, PairedCamera.fromJson(camera.toJson()))
    }

    @Test
    fun oldJsonWithoutClassicAddressLoads() {
        val json = """{"name":"Z_30_0000001","address":"AA:BB:CC:DD:EE:01","addressType":2,""" +
            """"device":1,"nonce":2,"controllerName":"ctrl"}"""
        val camera = PairedCamera.fromJson(json)
        assertNull(camera.classicAddress)
        assertEquals("Z_30_0000001", camera.name)
    }
}
