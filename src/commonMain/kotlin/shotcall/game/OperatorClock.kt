package shotcall.game

/** A monotonic game clock excludes time spent in an explicit booth interruption.
 *  Session scoring, round deadlines and the kiosk idle timer all consume this same time domain.
 */
internal class OperatorClock {
    private var pausedAt: Long? = null
    private var pausedTotal = 0L
    val paused: Boolean get() = pausedAt != null

    fun activeTime(wallTime: Long): Long = (pausedAt ?: wallTime) - pausedTotal

    fun pause(wallTime: Long): Boolean {
        if (paused) return false
        pausedAt = wallTime
        return true
    }

    fun resume(wallTime: Long): Boolean {
        val since = pausedAt ?: return false
        require(wallTime >= since) { "a monotonic clock cannot run backwards" }
        pausedTotal += wallTime - since
        pausedAt = null
        return true
    }
}
