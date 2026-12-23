package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import shotcall.game.BoothIdle
import shotcall.game.Deck
import shotcall.game.OperatorClock
import shotcall.game.Phase
import shotcall.game.Rules
import shotcall.game.Session

class OperatorClockTest {
    @Test fun excludesEveryPauseAndNeverMovesTheActiveDeadline() {
        val c = OperatorClock()
        assertEquals(1_000L, c.activeTime(1_000))
        assertTrue(c.pause(1_200))
        assertFalse(c.pause(5_000))
        assertEquals(1_200L, c.activeTime(50_000))
        assertTrue(c.resume(50_000))
        assertFalse(c.resume(60_000))
        assertEquals(1_500L, c.activeTime(50_300))
        assertTrue(c.pause(50_400))
        assertEquals(1_600L, c.activeTime(80_000))
        assertTrue(c.resume(80_000))
        assertEquals(1_700L, c.activeTime(80_100))
    }

    @Test fun lockedPlayerAndIdleTimerSurviveLongPauseWithIdenticalActiveScore() {
        val rules = Rules()
        val deck = Deck(List(6) { scenario("s$it", best = it % 3) }, 7)
        val c = OperatorClock()
        val paused = Session(rules, deck, 2, c.activeTime(1_000))
        val control = Session(rules, deck, 2, 1_000)
        val idle = BoothIdle(1_000)
        val best = assertIs<Phase.Deciding>(paused.phase).presentation.bestSlot
        assertTrue(paused.call(0, best, c.activeTime(1_700)))
        assertTrue(control.call(0, best, 1_700))
        idle.acceptedCall(c.activeTime(1_700))
        assertTrue(c.pause(2_000))
        val before = paused.phase
        val score = paused.scores
        val remaining = paused.remainingMs(c.activeTime(2_000))
        paused.advance(c.activeTime(20_000))
        assertEquals(before, paused.phase)
        assertEquals(score, paused.scores)
        assertEquals(remaining, paused.remainingMs(c.activeTime(20_000)))
        assertFalse(idle.shouldLeave(c.activeTime(20_000), paused.endsAt))
        assertTrue(c.resume(20_000))
        assertTrue(paused.call(1, best, c.activeTime(20_800)))
        assertTrue(control.call(1, best, 2_800))
        assertEquals(control.phase, paused.phase)
        assertEquals(control.scores, paused.scores)
        assertEquals(control.review, paused.review)
        assertEquals(control.remainingMs(2_800), paused.remainingMs(c.activeTime(20_800)))
    }

    @Test fun countdownRevealAndBuzzerUseSameActiveClockAcrossMultipleInterruptions() {
        val c = OperatorClock()
        val countdownEnd = 4_000L
        c.pause(2_000)
        assertEquals(2_000L, countdownEnd - c.activeTime(22_000))
        c.resume(22_000)
        assertEquals(4_000L, c.activeTime(24_000))
        val rules = Rules(sessionMs = 10_000)
        val s = Session(rules, Deck(listOf(scenario("one", best = 0)), 1), 1, c.activeTime(24_000))
        val best = assertIs<Phase.Deciding>(s.phase).presentation.bestSlot
        s.call(0, best, c.activeTime(25_000))
        val reveal = assertIs<Phase.Reveal>(s.phase)
        c.pause(25_500)
        s.advance(c.activeTime(55_500))
        assertEquals(reveal, s.phase)
        c.resume(55_500)
        s.advance(c.activeTime(56_601))
        assertIs<Phase.Deciding>(s.phase)
        c.pause(59_000)
        s.advance(c.activeTime(99_000))
        assertFalse(s.finished)
        c.resume(99_000)
        s.advance(c.activeTime(103_999))
        assertFalse(s.finished)
        s.advance(c.activeTime(104_000))
        assertTrue(s.finished)
    }
}
