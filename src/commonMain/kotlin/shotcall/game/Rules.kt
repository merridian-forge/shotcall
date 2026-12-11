package shotcall.game

import kotlin.math.roundToInt

/** Timing and scoring of a session. All durations are in milliseconds. */
data class Rules(
    val sessionMs: Long = 75_000,
    val decisionMs: Long = 6_000,
    /** How long the right call stays on screen when every player found it. */
    val revealMs: Long = 1_600,
    /** The same after a wrong call or a timeout: long enough to read why, and too long for guessing to pay. */
    val missRevealMs: Long = 3_200,
    val basePoints: Int = 100,
    val speedBonus: Int = 50,
    val maxMultiplier: Int = 5,
) {
    init {
        require(sessionMs > 0 && decisionMs > 0 && revealMs >= 0 && missRevealMs >= revealMs) { "durations must be positive" }
        require(basePoints >= 0 && speedBonus >= 0 && maxMultiplier >= 1) { "scoring values must not be negative" }
    }

    /** Multiplier applied to the next right call after [streak] right calls in a row. */
    fun multiplier(streak: Int): Int = (streak + 1).coerceIn(1, maxMultiplier)

    /** Speed bonus before the multiplier: full at 0 ms, nothing at the deadline. */
    fun speedBonusAt(elapsedMs: Long): Int {
        val left = 1.0 - elapsedMs.coerceIn(0, decisionMs).toDouble() / decisionMs
        return (speedBonus * left).roundToInt()
    }

    fun revealMs(everyoneRight: Boolean): Long = if (everyoneRight) revealMs else missRevealMs

    fun points(elapsedMs: Long, streak: Int, withSpeedBonus: Boolean): Int =
        (basePoints + if (withSpeedBonus) speedBonusAt(elapsedMs) else 0) * multiplier(streak)
}
