package info.skyblond.nsp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerIdentityTest {

    @Test
    fun derivationIsStableForSameSeedAndModel() {
        val first = ControllerIdentity.derive("android-id-1234", "Test Phone")
        val second = ControllerIdentity.derive("android-id-1234", "Test Phone")
        assertEquals(first, second)
    }

    @Test
    fun derivationChangesWithSeed() {
        val first = ControllerIdentity.derive("android-id-1234", "Test Phone")
        val second = ControllerIdentity.derive("android-id-5678", "Test Phone")
        assertNotEquals(first.device, second.device)
        assertNotEquals(first.nonce, second.nonce)
    }

    @Test
    fun deviceIdHasRequiredWireLsb() {
        repeat(20) { index ->
            val identity = ControllerIdentity.derive("seed-$index", "Test Phone")
            assertEquals(0x01L, identity.device and 0xFFL)
            assertTrue(identity.device in 0..0xFFFFFFFFL)
            assertTrue(identity.nonce in 0..0xFFFFFFFFL)
        }
    }

    @Test
    fun controllerNameMatchesSnapBridgeShapeAndFitsIdCharacteristic() {
        val longModel = "Very Long Device Model Name That Exceeds Limit"
        val identity = ControllerIdentity.derive("android-id-1234", longModel)
        assertTrue(identity.controllerName.startsWith("Android_"))
        assertTrue(Regex("_\\d{4}$").containsMatchIn(identity.controllerName))
        assertTrue(identity.controllerName.toByteArray(Charsets.US_ASCII).size <= 32)
    }
}
