package info.skyblond.nsp.service

/** Location snapshot kept by [LocationSendStateMachine]; avoids depending on Android Location in tests. */
data class GeoFix(
    val latitude: Double,
    val longitude: Double
)

/**
 * Tracks the in-flight GEO write so "sent" and the throttling history only advance when the
 * camera acknowledges the write. Kept free of Android dependencies for unit testing.
 */
class LocationSendStateMachine(
    private val now: () -> Long = System::currentTimeMillis
) {
    private data class PendingWrite(val token: Long, val location: GeoFix?)

    private var nextToken = 0L
    private var pending: PendingWrite? = null

    var transferState: LocationTransferState = LocationTransferState.Idle
        private set

    /** Location of the last acknowledged send, used for distance throttling. */
    var lastSentLocation: GeoFix? = null
        private set

    /** Acknowledgement time of the last acknowledged send, used for interval throttling. */
    var lastSentTime: Long? = null
        private set

    /** Number of GEO payloads the camera has acknowledged in this machine's lifetime. */
    var sentCount: Int = 0
        private set

    /** True after a failure until the next camera session, so writes do not pile up on a dead link. */
    var isPaused: Boolean = false
        private set

    val pendingToken: Long?
        get() = pending?.token

    val isSending: Boolean
        get() = pending != null

    /**
     * Start tracking a write. Returns its token, or null when another write is in flight or
     * sending is paused after a failure.
     */
    fun beginSend(location: GeoFix?): Long? {
        if (isPaused || pending != null) return null
        val token = ++nextToken
        pending = PendingWrite(token, location)
        transferState = LocationTransferState.Sending
        return token
    }

    /** Record camera acknowledgement for [token]. Stale or mismatched tokens are ignored. */
    fun onAcknowledged(token: Long): Boolean {
        val write = pending?.takeIf { it.token == token } ?: return false
        pending = null
        sentCount++
        write.location?.let {
            lastSentLocation = it
            lastSentTime = now()
        }
        transferState = LocationTransferState.Sent
        return true
    }

    /** Record an explicit camera rejection (ATT 0x80). */
    fun onRejected(token: Long, reason: String): Boolean = fail(token, reason)

    /** Record a write error other than an explicit rejection. */
    fun onWriteFailed(token: Long, reason: String): Boolean = fail(token, reason)

    /** Record a missing acknowledgement; sending stays paused until the connection is reset. */
    fun onTimedOut(token: Long, reason: String): Boolean = fail(token, reason)

    private fun fail(token: Long, reason: String): Boolean {
        if (pending?.token != token) return false
        pending = null
        isPaused = true
        transferState = LocationTransferState.Failed(reason)
        return true
    }

    /**
     * The BLE session ended: abandon any in-flight write and clear non-failure state, but keep
     * a failure visible until the next connection or send attempt.
     */
    fun onConnectionEnded() {
        pending = null
        if (transferState !is LocationTransferState.Failed) {
            transferState = LocationTransferState.Idle
        }
    }

    /** A new camera session is ready: clear the pause and state while keeping throttle history. */
    fun resetForConnection() {
        pending = null
        isPaused = false
        transferState = LocationTransferState.Idle
    }
}
