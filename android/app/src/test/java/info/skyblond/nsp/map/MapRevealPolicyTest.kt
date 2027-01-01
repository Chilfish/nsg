package info.skyblond.nsp.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapRevealPolicyTest {

    @Test
    fun mapStaysHiddenUntilStyleIsReadyAndInitialCameraIsApplied() {
        assertFalse(MapRevealPolicy.shouldReveal(styleReady = false, initialCameraApplied = false))
        assertFalse(MapRevealPolicy.shouldReveal(styleReady = true, initialCameraApplied = false))
        assertFalse(MapRevealPolicy.shouldReveal(styleReady = false, initialCameraApplied = true))
    }

    @Test
    fun mapRevealsOnceStyleAndInitialCameraAreReady() {
        assertTrue(MapRevealPolicy.shouldReveal(styleReady = true, initialCameraApplied = true))
    }

    @Test
    fun loadFailureRevealsTheMapSoTheProblemChipCanShow() {
        assertTrue(MapRevealPolicy.shouldReveal(styleReady = false, initialCameraApplied = false, loadFailed = true))
        assertTrue(MapRevealPolicy.shouldReveal(styleReady = true, initialCameraApplied = false, loadFailed = true))
    }

    @Test
    fun placeholderIsReadyByDefaultAndTestsCanHoldIt() {
        assertTrue(MapRevealPolicy.placeholderRevealed(override = null))
        assertTrue(MapRevealPolicy.placeholderRevealed(override = true))
        assertFalse(MapRevealPolicy.placeholderRevealed(override = false))
    }
}
