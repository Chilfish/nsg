package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationSendStateMachineTest {

    private val fix = GeoFix(latitude = 39.9, longitude = 116.4)
    private val otherFix = GeoFix(latitude = 40.0, longitude = 116.5)

    @Test
    fun acknowledgementRecordsSentLocationAndTime() {
        var now = 1_000L
        val machine = LocationSendStateMachine(now = { now })

        val token = machine.beginSend(fix)
        assertNotNull(token)
        assertEquals(LocationTransferState.Sending, machine.transferState)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)

        now = 2_500L
        assertTrue(machine.onAcknowledged(token!!))
        assertEquals(LocationTransferState.Sent, machine.transferState)
        assertEquals(fix, machine.lastSentLocation)
        assertEquals(2_500L, machine.lastSentTime)
        assertFalse(machine.isPaused)
        assertNull(machine.pendingToken)
    }

    @Test
    fun onlyOneWriteCanBeInFlight() {
        val machine = LocationSendStateMachine(now = { 1_000L })

        val token = machine.beginSend(fix)
        assertTrue(machine.isSending)
        assertNull(machine.beginSend(otherFix))

        assertTrue(machine.onAcknowledged(token!!))
        assertFalse(machine.isSending)
        assertNotNull(machine.beginSend(otherFix))
    }

    @Test
    fun acknowledgementWithoutLocationDoesNotChangeThrottle() {
        val machine = LocationSendStateMachine(now = { 1_000L })

        val token = machine.beginSend(null)!!
        assertTrue(machine.onAcknowledged(token))
        assertEquals(LocationTransferState.Sent, machine.transferState)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
    }

    @Test
    fun rejectionMarksFailedAndPausesUntilConnectionReset() {
        var now = 1_000L
        val machine = LocationSendStateMachine(now = { now })
        val token = machine.beginSend(fix)!!

        assertTrue(machine.onRejected(token, "camera rejected the update"))
        assertEquals(LocationTransferState.Failed("camera rejected the update"), machine.transferState)
        assertTrue(machine.isPaused)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
        assertNull(machine.beginSend(fix))

        now = 5_000L
        machine.resetForConnection()
        assertEquals(LocationTransferState.Idle, machine.transferState)
        assertFalse(machine.isPaused)
        assertNotNull(machine.beginSend(fix))
    }

    @Test
    fun writeErrorMarksFailedWithoutRecordingSend() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        val token = machine.beginSend(fix)!!

        assertTrue(machine.onWriteFailed(token, "Bluetooth write failed (status 133)"))
        assertEquals(
            LocationTransferState.Failed("Bluetooth write failed (status 133)"),
            machine.transferState
        )
        assertTrue(machine.isPaused)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
    }

    @Test
    fun timeoutMarksFailedAndBlocksNewWritesUntilReconnect() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        val token = machine.beginSend(fix)!!

        assertTrue(machine.onTimedOut(token, "the camera did not respond in time"))
        assertEquals(
            LocationTransferState.Failed("the camera did not respond in time"),
            machine.transferState
        )
        assertTrue(machine.isPaused)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
        assertNull(machine.beginSend(fix))
        assertNull(machine.beginSend(otherFix))

        machine.resetForConnection()
        assertEquals(LocationTransferState.Idle, machine.transferState)
        assertFalse(machine.isPaused)
        assertNotNull(machine.beginSend(otherFix))
    }

    @Test
    fun lateAcknowledgementAfterTimeoutIsIgnored() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        val token = machine.beginSend(fix)!!
        assertTrue(machine.onTimedOut(token, "timed out"))

        assertFalse(machine.onAcknowledged(token))
        assertEquals(LocationTransferState.Failed("timed out"), machine.transferState)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
        assertTrue(machine.isPaused)
    }

    @Test
    fun connectionEndedKeepsFailureVisibleUntilNextSession() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        assertTrue(machine.onTimedOut(machine.beginSend(fix)!!, "timed out"))

        machine.onConnectionEnded()
        assertEquals(LocationTransferState.Failed("timed out"), machine.transferState)
        assertTrue(machine.isPaused)
        assertNull(machine.pendingToken)

        machine.resetForConnection()
        assertEquals(LocationTransferState.Idle, machine.transferState)
    }

    @Test
    fun connectionEndedDuringSendingReturnsToIdle() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        machine.beginSend(fix)

        machine.onConnectionEnded()
        assertEquals(LocationTransferState.Idle, machine.transferState)
        assertFalse(machine.isSending)
        assertNull(machine.lastSentLocation)
        assertNull(machine.lastSentTime)
    }

    @Test
    fun resetForConnectionKeepsLastAcknowledgedThrottleHistory() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        assertTrue(machine.onAcknowledged(machine.beginSend(fix)!!))

        machine.resetForConnection()
        assertEquals(fix, machine.lastSentLocation)
        assertEquals(1_000L, machine.lastSentTime)
    }

    @Test
    fun sentCountIncrementsOnlyOnAcknowledgement() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        assertEquals(0, machine.sentCount)

        val first = machine.beginSend(fix)!!
        assertEquals(0, machine.sentCount)
        assertTrue(machine.onAcknowledged(first))
        assertEquals(1, machine.sentCount)

        val rejected = machine.beginSend(fix)!!
        assertTrue(machine.onRejected(rejected, "rejected"))
        assertEquals(1, machine.sentCount)

        machine.resetForConnection()
        val failed = machine.beginSend(fix)!!
        assertTrue(machine.onWriteFailed(failed, "write failed"))
        assertEquals(1, machine.sentCount)

        machine.resetForConnection()
        val timedOut = machine.beginSend(fix)!!
        assertTrue(machine.onTimedOut(timedOut, "timed out"))
        assertEquals(1, machine.sentCount)
    }

    @Test
    fun staleAcknowledgementDoesNotIncrementSentCount() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        val first = machine.beginSend(fix)!!
        assertTrue(machine.onTimedOut(first, "timed out"))

        assertFalse(machine.onAcknowledged(first))
        assertEquals(0, machine.sentCount)

        machine.resetForConnection()
        val second = machine.beginSend(fix)!!
        assertFalse(machine.onAcknowledged(second + 1))
        assertEquals(0, machine.sentCount)
    }

    @Test
    fun sentCountPersistsAcrossConnections() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        assertTrue(machine.onAcknowledged(machine.beginSend(fix)!!))
        assertTrue(machine.onAcknowledged(machine.beginSend(otherFix)!!))

        machine.onConnectionEnded()
        machine.resetForConnection()
        assertEquals(2, machine.sentCount)
    }

    @Test
    fun acknowledgementWithoutLocationStillIncrementsSentCount() {
        val machine = LocationSendStateMachine(now = { 1_000L })
        assertTrue(machine.onAcknowledged(machine.beginSend(null)!!))
        assertEquals(1, machine.sentCount)
    }
}
