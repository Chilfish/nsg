package info.skyblond.nsp.ble

/**
 * Pure Kotlin FIFO queue enforcing a single in-flight GATT operation at a time,
 * with bounded retry backoff when the platform stack refuses a dispatch.
 *
 * [maxAttempts] counts total dispatches of one operation (the initial dispatch included).
 */
class GattOperationQueue<T>(
    private val maxAttempts: Int = 3,
    private val baseRetryDelayMs: Long = 250L
) {
    private class Entry<T>(val operation: T, var attempts: Int = 0)

    private val pending = ArrayDeque<Entry<T>>()
    private var inFlightEntry: Entry<T>? = null

    val inFlight: T?
        get() = inFlightEntry?.operation

    val pendingSize: Int
        get() = pending.size

    val hasInFlight: Boolean
        get() = inFlightEntry != null

    sealed interface RefusalOutcome<T> {
        data class Retry<T>(
            val operation: T,
            val attempt: Int,
            val delayMs: Long
        ) : RefusalOutcome<T>

        /** [operation] was refused for the last time; [dropped] were queued behind it. */
        data class Exhausted<T>(
            val operation: T,
            val dropped: List<T>
        ) : RefusalOutcome<T>
    }

    fun enqueue(operation: T) {
        pending.addLast(Entry(operation))
    }

    fun beginNextDispatch(): T? {
        if (inFlightEntry != null) return null
        val next = pending.removeFirstOrNull() ?: return null
        inFlightEntry = next
        return next.operation
    }

    fun onDispatchRefused(): RefusalOutcome<T>? {
        val entry = inFlightEntry ?: return null
        inFlightEntry = null
        return if (entry.attempts + 1 < maxAttempts) {
            entry.attempts++
            pending.addFirst(entry)
            RefusalOutcome.Retry(
                operation = entry.operation,
                attempt = entry.attempts,
                delayMs = baseRetryDelayMs * entry.attempts
            )
        } else {
            val dropped = pending.map { it.operation }
            pending.clear()
            RefusalOutcome.Exhausted(entry.operation, dropped)
        }
    }

    /**
     * Completes the in-flight operation only when [expected] is the one currently in flight.
     * Returns null and leaves the queue untouched for a callback that belongs to another
     * operation (e.g. a late callback for an operation abandoned by the watchdog).
     */
    fun onCallbackCompleted(expected: T): T? {
        val entry = inFlightEntry ?: return null
        if (entry.operation != expected) return null
        inFlightEntry = null
        return entry.operation
    }

    /** Clears all queued work and returns the cleared operations, in-flight first. */
    fun clear(): List<T> {
        val cleared = ArrayList<T>(pending.size + 1)
        inFlightEntry?.let { cleared.add(it.operation) }
        inFlightEntry = null
        pending.forEach { cleared.add(it.operation) }
        pending.clear()
        return cleared
    }
}
