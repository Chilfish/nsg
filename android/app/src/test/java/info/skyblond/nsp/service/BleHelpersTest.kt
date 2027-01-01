package info.skyblond.nsp.service

import info.skyblond.nsp.data.PairedCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleHelpersTest {

    private val savedCamera = PairedCamera(
        name = "Z7_2_1234567",
        address = "AA:BB:CC:DD:EE:FF",
        addressType = 2,
        device = 0x244B5D44L,
        nonce = 0x981064F7L,
        controllerName = "Android_Test_0001"
    )

    @Test
    fun matchesSavedCameraByExactOrCaseInsensitiveName() {
        assertTrue(BleHelpers.matchesSavedCamera("Z7_2_1234567", null, savedCamera, null))
        assertTrue(BleHelpers.matchesSavedCamera(" z7_2_1234567 ", null, savedCamera, null))
    }

    @Test
    fun matchesSavedCameraByTruncatedPrefix() {
        assertTrue(BleHelpers.matchesSavedCamera("Z7_2_12", null, savedCamera, null))
        assertFalse(BleHelpers.matchesSavedCamera("Z7_", null, savedCamera, null))
    }

    @Test
    fun matchesSavedCameraByDeviceIdOnlyWhenNameIsMissingOrBlank() {
        assertTrue(BleHelpers.matchesSavedCamera(null, savedCamera.device, savedCamera, null))
        assertTrue(BleHelpers.matchesSavedCamera("   ", savedCamera.device, savedCamera, null))
        assertTrue(BleHelpers.matchesSavedCamera(null, 0x11223344L, savedCamera, 0x11223344L))
    }

    @Test
    fun rejectsDifferentCameraNameEvenWhenDeviceIdMatches() {
        assertFalse(BleHelpers.matchesSavedCamera("Z8_9999999", savedCamera.device, savedCamera, null))
        assertFalse(BleHelpers.matchesSavedCamera("Z8_9999999", 0x11223344L, savedCamera, 0x11223344L))
    }

    @Test
    fun rejectsUnmatchedOrMissingIdentity() {
        assertFalse(BleHelpers.matchesSavedCamera(null, null, savedCamera, null))
        assertFalse(BleHelpers.matchesSavedCamera(null, 0xDEADBEEFL, savedCamera, null))
    }

    @Test
    fun controllerNameIsSanitizedAndFitsTheIdCharacteristic() {
        val name = BleHelpers.snapBridgeControllerName("Model\u0001 Name", "_0042")
        assertEquals("Android_Model__Name_0042", name)
        assertTrue(name.length <= 32)
        assertEquals(32, BleHelpers.snapBridgeControllerName("A".repeat(100), "_0000").length)
    }

    @Test
    fun parsesAwakeAndStandbyAdvertisementStates() {
        val awake = byteArrayOf(0x99.toByte(), 0x03, 0x01, 0x7A, 0x82.toByte(), 0x25, 0x1E)
        val standby = byteArrayOf(0x99.toByte(), 0x03, 0x01, 0x7A, 0x82.toByte(), 0x25, 0x1F)
        assertEquals(false, BleHelpers.parseCameraStandby(awake))
        assertEquals(true, BleHelpers.parseCameraStandby(standby))
        assertNull(BleHelpers.parseCameraStandby(byteArrayOf(0x99.toByte(), 0x03, 0x01, 0x7A, 0x82.toByte(), 0x25)))
        assertNull(BleHelpers.parseCameraStandby(awake.copyOf().also { it[6] = 0x20 }))
        assertNull(BleHelpers.parseCameraStandby(awake.copyOf().also { it[0] = 0x98.toByte() }))
    }
}
