package shotcall

import shotcall.game.BoothIdle
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoothIdleTest {
    @Test
    fun aWalkAwayReturnsToTheBoothAfterTwelveSeconds() {
        val idle = BoothIdle(startedAt = 3_000)
        assertFalse(idle.shouldLeave(now = 14_999, endsAt = 78_000))
        assertTrue(idle.shouldLeave(now = 15_000, endsAt = 78_000))
    }

    @Test
    fun aValidCallRestartsTheWindowForEitherDuelPlayer() {
        val idle = BoothIdle(startedAt = 0)
        idle.acceptedCall(atMs = 5_000)
        idle.acceptedCall(atMs = 10_000)
        assertFalse(idle.shouldLeave(now = 21_999, endsAt = 75_000))
        assertTrue(idle.shouldLeave(now = 22_000, endsAt = 75_000))
    }

    @Test
    fun theBuzzerAlwaysKeepsTheNormalResult() {
        val idle = BoothIdle(startedAt = 0)
        assertFalse(idle.shouldLeave(now = 75_000, endsAt = 75_000))
        assertFalse(idle.shouldLeave(now = 76_000, endsAt = 75_000))
    }
}
