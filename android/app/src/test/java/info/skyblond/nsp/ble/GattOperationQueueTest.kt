package info.skyblond.nsp.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GattOperationQueueTest {

    @Test
    fun dispatchesOperationsSequentiallyInFifoOrder() {
        val queue = GattOperationQueue<String>(maxAttempts = 3, baseRetryDelayMs = 250L)
        queue.enqueue("CCCD_PAIR")
        queue.enqueue("CCCD_NOT1")
        queue.enqueue("PAIR_STAGE1")

        assertEquals("CCCD_PAIR", queue.beginNextDispatch())
        assertTrue(queue.hasInFlight)
        assertEquals("CCCD_PAIR", queue.inFlight)
        assertEquals(2, queue.pendingSize)
        assertNull(queue.beginNextDispatch())

        assertEquals("CCCD_PAIR", queue.onCallbackCompleted("CCCD_PAIR"))
        assertFalse(queue.hasInFlight)
        assertEquals("CCCD_NOT1", queue.beginNextDispatch())
        assertEquals("CCCD_NOT1", queue.onCallbackCompleted("CCCD_NOT1"))
        assertEquals("PAIR_STAGE1", queue.beginNextDispatch())
        assertEquals("PAIR_STAGE1", queue.onCallbackCompleted("PAIR_STAGE1"))
        assertNull(queue.beginNextDispatch())
        assertNull(queue.onCallbackCompleted("PAIR_STAGE1"))
    }

    @Test
    fun callbackForAnotherOperationLeavesInFlightUntouched() {
        val queue = GattOperationQueue<String>(maxAttempts = 3, baseRetryDelayMs = 250L)
        queue.enqueue("GEO")
        queue.enqueue("PAIR")

        assertEquals("GEO", queue.beginNextDispatch())
        assertNull(queue.onCallbackCompleted("PAIR"))
        assertTrue(queue.hasInFlight)
        assertEquals("GEO", queue.inFlight)
        assertEquals(1, queue.pendingSize)

        assertEquals("GEO", queue.onCallbackCompleted("GEO"))
        assertFalse(queue.hasInFlight)
        assertEquals("PAIR", queue.beginNextDispatch())
    }

    @Test
    fun retriesRefusedOperationAtFrontWithBackoffThenExhaustsWithDroppedTail() {
        val queue = GattOperationQueue<String>(maxAttempts = 3, baseRetryDelayMs = 250L)
        queue.enqueue("OP_1")
        queue.enqueue("OP_2")

        assertEquals("OP_1", queue.beginNextDispatch())
        assertEquals(GattOperationQueue.RefusalOutcome.Retry("OP_1", 1, 250L), queue.onDispatchRefused())
        assertFalse(queue.hasInFlight)

        assertEquals("OP_1", queue.beginNextDispatch())
        assertEquals(GattOperationQueue.RefusalOutcome.Retry("OP_1", 2, 500L), queue.onDispatchRefused())

        assertEquals("OP_1", queue.beginNextDispatch())
        assertEquals(
            GattOperationQueue.RefusalOutcome.Exhausted("OP_1", listOf("OP_2")),
            queue.onDispatchRefused()
        )
        assertEquals(0, queue.pendingSize)
        assertNull(queue.inFlight)
        assertNull(queue.beginNextDispatch())
    }

    @Test
    fun clearReturnsInFlightFirstThenPendingOperations() {
        val queue = GattOperationQueue<String>()
        queue.enqueue("OP_1")
        queue.enqueue("OP_2")
        queue.enqueue("OP_3")
        assertEquals("OP_1", queue.beginNextDispatch())

        assertEquals(listOf("OP_1", "OP_2", "OP_3"), queue.clear())
        assertFalse(queue.hasInFlight)
        assertEquals(0, queue.pendingSize)
        assertNull(queue.beginNextDispatch())
    }
}
