package info.skyblond.nsp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairedCameraTest {
    @Test
    fun jsonRoundTripKeepsClassicAddress() {
        val camera = PairedCamera(
            name = "Mock_Camera_0001",
            address = "00:11:22:33:44:55",
            addressType = 2,
            device = 0x0A0B0C0DL,
            nonce = 0x01020304L,
            controllerName = "Mock_Controller_0001",
            classicAddress = "AA:BB:CC:DD:EE:02"
        )
        assertEquals(camera, PairedCamera.fromJson(camera.toJson()))
    }

    @Test
    fun oldJsonWithoutClassicAddressLoads() {
        val json = """{"name":"Mock_Camera_0001","address":"00:11:22:33:44:55","addressType":2,""" +
            """"device":1,"nonce":2,"controllerName":"mock-controller"}"""
        val camera = PairedCamera.fromJson(json)
        assertNull(camera.classicAddress)
        assertNull(camera.serial)
        assertNull(camera.alias)
        assertEquals("Mock_Camera_0001", camera.name)
        assertEquals("Mock_Camera_0001", camera.displayName)
    }

    @Test
    fun jsonRoundTripKeepsAliasAndDisplayNamePrefersIt() {
        val camera = PairedCamera(
            name = "Mock_Camera_0001",
            address = "00:11:22:33:44:55",
            addressType = 2,
            device = 0x0A0B0C0DL,
            nonce = 0x01020304L,
            controllerName = "Mock_Controller_0001",
            alias = "Trip camera"
        )
        assertEquals(camera, PairedCamera.fromJson(camera.toJson()))
        assertEquals("Trip camera", camera.displayName)
    }

    @Test
    fun normalizeAliasTrimsAndTreatsBlankAsNull() {
        assertNull(PairedCamera.normalizeAlias("   "))
        assertNull(PairedCamera.normalizeAlias(null))
        assertEquals("Trip camera", PairedCamera.normalizeAlias("  Trip camera  "))
        assertEquals(PairedCamera.MAX_ALIAS_LENGTH, PairedCamera.normalizeAlias("x".repeat(60))?.length)
    }

    @Test
    fun jsonRoundTripKeepsSerial() {
        val camera = PairedCamera(
            name = "Mock_Camera_0001",
            address = "00:11:22:33:44:55",
            addressType = 2,
            device = 1L,
            nonce = 2L,
            controllerName = "mock-controller",
            serial = "MOCK0001"
        )
        assertEquals(camera, PairedCamera.fromJson(camera.toJson()))
    }
}
