package info.skyblond.nsp.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationAccuracyTest {

    @Test
    fun offersTheFourThresholdsWithTwentyMetersAsDefault() {
        assertEquals(listOf(10, 20, 50, 100), LocationAccuracy.entries.map { it.meters })
        assertEquals(LocationAccuracy.TWENTY, LocationAccuracy.DEFAULT)
        assertEquals(20, LocationAccuracy.DEFAULT.meters)
    }

    @Test
    fun storedMetersResolveToKnownThresholdsAndFallBackToDefault() {
        LocationAccuracy.entries.forEach { option ->
            assertEquals(option, LocationAccuracy.fromMeters(option.meters))
        }
        assertEquals(LocationAccuracy.TWENTY, LocationAccuracy.fromMeters(null))
        assertEquals(LocationAccuracy.TWENTY, LocationAccuracy.fromMeters(30))
    }
}
