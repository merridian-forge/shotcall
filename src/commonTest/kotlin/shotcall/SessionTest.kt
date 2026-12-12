package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import shotcall.game.Deck
import shotcall.game.Phase
import shotcall.game.Rules
import shotcall.game.Session

class SessionTest {
    private val rules = Rules()
    private val deck = Deck(List(6) { scenario("s$it", best = it % 3) }, seed = 7)

    private fun session(players: Int = 1, rules: Rules = this.rules) = Session(rules, deck, players, startedAt = 1_000)

    private fun Session.deciding() = assertIs<Phase.Deciding>(phase)
    private fun Session.reveal() = assertIs<Phase.Reveal>(phase)
    private fun Session.best() = deciding().presentation.bestSlot
    private fun Session.wrong() = (best() + 1) % 3

    @Test
    fun instantRightCallScoresBaseAndFullBonus() {
        val s = session()
        assertTrue(s.call(0, s.best(), 1_000))
        val outcome = s.reveal().outcomes.single()
        assertEquals(150, outcome.points)
        assertTrue(outcome.correct && outcome.speedBonus)
        assertEquals(150, s.scores[0].score)
    }

    @Test
    fun speedBonusFadesToZeroAtTheDeadline() {
        assertEquals(50, rules.speedBonusAt(0))
        assertEquals(25, rules.speedBonusAt(3_000))
        assertEquals(0, rules.speedBonusAt(6_000))
        assertEquals(0, rules.speedBonusAt(9_000))
        assertEquals(50, rules.speedBonusAt(-5))
    }

    @Test
    fun streakRaisesTheMultiplierUpToFive() {
        val s = session(rules = Rules(revealMs = 0, missRevealMs = 0))
        var now = 1_000L
        val gained = List(7) {
            s.call(0, s.best(), now)
            val points = s.reveal().outcomes.single().points
            now += 10
            s.advance(now)
            points
        }
        assertEquals(listOf(150, 300, 450, 600, 750, 750, 750), gained)
        assertEquals(7, s.scores[0].bestStreak)
    }

    @Test
    fun wrongCallResetsTheStreak() {
        val s = session(rules = Rules(revealMs = 0, missRevealMs = 0))
        s.call(0, s.best(), 1_000); s.advance(1_001)
        s.call(0, s.best(), 1_001); s.advance(1_002)
        s.call(0, s.wrong(), 1_002)
        assertEquals(0, s.reveal().outcomes.single().points)
        s.advance(1_003)
        assertEquals(0, s.scores[0].streak)
        assertEquals(2, s.scores[0].bestStreak)
        s.call(0, s.best(), 1_003)
        assertEquals(rules.points(0, streak = 0, withSpeedBonus = true), s.reveal().outcomes.single().points)
        assertEquals(3, s.scores[0].correct)
        assertEquals(4, s.scores[0].answered)
    }

    @Test
    fun noCallInTimeCountsAsWrong() {
        val s = session()
        s.call(0, s.best(), 1_000)
        s.advance(1_000 + rules.revealMs)
        val second = s.deciding()
        s.advance(second.deadline)
        val outcome = s.reveal().outcomes.single()
        assertNull(outcome.call)
        assertFalse(outcome.correct)
        assertEquals(0, s.scores[0].streak)
        assertEquals(2, s.scores[0].answered)
        assertEquals(second.deadline + rules.missRevealMs, s.reveal().endsAt)
    }

    @Test
    fun lateCallIsRefused() {
        val s = session()
        val deadline = s.deciding().deadline
        assertFalse(s.call(0, s.best(), deadline))
        assertEquals(0, s.scores[0].score)
    }

    @Test
    fun secondCallAndUnknownSlotAreRefused() {
        val s = session(players = 2)
        assertFalse(s.call(0, 3, 1_100))
        assertFalse(s.call(0, -1, 1_100))
        assertTrue(s.call(0, s.wrong(), 1_100))
        assertFalse(s.call(0, s.best(), 1_200))
        assertFailsWith<IllegalArgumentException> { s.call(2, 0, 1_200) }
    }

    @Test
    fun callDuringRevealIsRefused() {
        val s = session()
        s.call(0, s.best(), 1_000)
        assertFalse(s.call(0, 0, 1_100))
    }

    @Test
    fun sameDeckAndCallsGiveTheSameRun() {
        fun run(): List<Int> {
            val s = session()
            var now = 1_000L
            val scores = mutableListOf<Int>()
            while (!s.finished) {
                (s.phase as? Phase.Deciding)?.let { s.call(0, (it.number * 2) % 3, now + 700) }
                now += 900
                s.advance(now)
                scores += s.scores[0].score
            }
            return scores
        }
        assertEquals(run(), run())
    }

    @Test
    fun sessionEndsWhenTheClockRunsOut() {
        val s = session()
        s.advance(1_000 + rules.sessionMs - 1)
        assertFalse(s.finished)
        s.advance(1_000 + rules.sessionMs + rules.missRevealMs)
        assertTrue(s.finished)
        assertFalse(s.call(0, 0, 1_000 + rules.sessionMs + 10_000))
        assertEquals(0, s.remainingMs(1_000 + rules.sessionMs + 5))
    }

    @Test
    fun situationCutShortByTheSessionClockIsNotCountedWrong() {
        // 10 s session, no call: the first situation times out at 6 s, the second starts at 9.2 s and is cut at 10 s.
        val s = session(rules = Rules(sessionMs = 10_000))
        s.advance(1_000 + 9_999)
        val last = s.deciding()
        assertEquals(1, last.number)
        assertEquals(s.endsAt, last.deadline)
        s.advance(s.endsAt)
        assertTrue(s.finished)
        assertEquals(1, s.scores[0].answered)
    }

    @Test
    fun callMadeBeforeTheSessionClockCutsADuelSituationStillScores() {
        val s = session(players = 2, rules = Rules(sessionMs = 10_000))
        s.advance(1_000 + 9_200)
        assertTrue(s.call(1, s.best(), 1_000 + 9_700))
        s.advance(s.endsAt)
        assertTrue(s.finished)
        assertEquals(1, s.scores[0].answered)
        assertEquals(2, s.scores[1].answered)
        assertEquals(100 + rules.speedBonusAt(500), s.scores[1].score)
    }

    @Test
    fun duelWaitsForBothPlayersAndGivesTheBonusToTheFasterRightCall() {
        val s = session(players = 2)
        val best = s.best()
        s.call(1, best, 2_000)
        s.deciding()
        s.call(0, best, 3_000)
        val (first, second) = s.reveal().outcomes
        assertTrue(first.correct && !first.speedBonus)
        assertEquals(100, first.points)
        assertTrue(second.correct && second.speedBonus)
        assertEquals(100 + rules.speedBonusAt(1_000), second.points)
        assertEquals(3_000 + rules.revealMs, s.reveal().endsAt)
    }

    @Test
    fun duelFastWrongCallDoesNotTakeTheBonus() {
        val s = session(players = 2)
        s.call(0, s.wrong(), 1_100)
        s.call(1, s.best(), 4_000)
        val (first, second) = s.reveal().outcomes
        assertFalse(first.correct)
        assertTrue(second.speedBonus)
        assertEquals(100 + rules.speedBonusAt(3_000), second.points)
    }

    @Test
    fun duelTieGivesBothTheBonus() {
        val s = session(players = 2)
        val best = s.best()
        s.call(0, best, 2_500)
        s.call(1, best, 2_500)
        assertTrue(s.reveal().outcomes.all { it.speedBonus && it.points == 100 + rules.speedBonusAt(1_500) })
    }

    @Test
    fun duelPlayerWhoDoesNotCallTimesOutAlone() {
        val s = session(players = 2)
        s.call(0, s.best(), 1_500)
        s.advance(s.deciding().deadline)
        val (first, second) = s.reveal().outcomes
        assertTrue(first.correct)
        assertNull(second.call)
        assertEquals(1, s.scores[1].answered)
        assertEquals(0, s.scores[1].correct)
    }

    @Test
    fun wrongCallKeepsTheReasonOnScreenLonger() {
        val right = session().also { it.call(0, it.best(), 2_000) }
        assertEquals(2_000 + rules.revealMs, right.reveal().endsAt)
        val wrong = session().also { it.call(0, it.wrong(), 2_000) }
        assertEquals(2_000 + rules.missRevealMs, wrong.reveal().endsAt)
        val split = session(players = 2).also { it.call(0, it.best(), 2_000); it.call(1, it.wrong(), 2_500) }
        assertEquals(2_500 + rules.missRevealMs, split.reveal().endsAt)
    }

    @Test
    fun guessingAtFullSpeedScoresFarLessThanReadingTheRound() {
        fun run(thinkMs: Long, pick: (Session) -> Int): Int {
            val s = session()
            while (!s.finished) {
                val phase = s.phase
                if (phase is Phase.Deciding) s.call(0, pick(s), phase.startedAt + thinkMs) else s.advance((phase as Phase.Reveal).endsAt)
            }
            return s.scores[0].score
        }
        val careful = run(thinkMs = 3_000) { it.best() }
        val guessing = run(thinkMs = 150) { (it.deciding().number * 7 + 1) % 3 }
        assertTrue(careful > guessing * 3, "careful $careful, guessing $guessing")
    }

    @Test
    fun aStaleButtonCannotAnswerAnUnseenRoundAfterADelayedFrame() {
        val s = session()
        assertFalse(s.call(0, 0, 10_300))
        assertEquals(1, s.deciding().number)
        assertTrue(s.deciding().calls.isEmpty())
        assertEquals(1, s.review.size)
        assertTrue(s.call(0, s.best(), 10_310))
    }

    @Test
    fun aKeyAtTheEndOfRevealCannotAnswerTheNextRound() {
        val s = session()
        s.call(0, s.best(), 1_100)
        assertFalse(s.call(0, 0, s.reveal().endsAt))
        assertTrue(s.deciding().calls.isEmpty())
    }

    @Test
    fun endingDuringRevealStopsExactlyOnTheBuzzer() {
        val s = session(rules = Rules(sessionMs = 1_000))
        assertTrue(s.call(0, s.wrong(), s.endsAt - 1))
        s.advance(s.endsAt)
        assertTrue(s.finished)
        assertEquals(1, s.review.size)
    }

    @Test
    fun fullDecisionWindowEndingExactlyOnTheBuzzerCountsAsTimeout() {
        val s = session(rules = Rules(sessionMs = 6_000))
        s.advance(s.endsAt)
        assertEquals(1, s.scores.single().answered)
        assertFalse(s.review.single().players.single()!!.correct)
    }

    @Test
    fun reviewUsesTheDisplayedShuffleAndKeepsBothDuelChoicesAndTimes() {
        val s = session(players = 2)
        val displayed = s.deciding()
        val picked = s.wrong()
        s.call(0, picked, 1_120)
        s.call(1, displayed.presentation.bestSlot, 1_990)
        val round = s.review.single()
        assertEquals(displayed.presentation.calls[picked], round.presentation.calls[round.players[0]!!.call!!.slot])
        assertEquals(120, round.players[0]!!.call!!.atMs - round.startedAt)
        assertEquals(s.scores[1].score, round.players[1]!!.points)
        assertEquals(displayed.presentation.scenario.best, round.presentation.order[round.players[1]!!.call!!.slot])
    }

    @Test
    fun aShortFinalRoundIncludesOnlyScoredSeats() {
        val s = session(players = 2, rules = Rules(sessionMs = 1_000))
        s.call(1, s.best(), 1_800)
        s.advance(s.endsAt)
        assertNull(s.review.single().players[0])
        assertTrue(s.review.single().players[1]!!.correct)
        val silent = session(rules = Rules(sessionMs = 1_000))
        silent.advance(silent.endsAt)
        assertTrue(silent.review.isEmpty())
    }

    @Test
    fun rulesRejectNonsense() {
        assertFailsWith<IllegalArgumentException> { Rules(revealMs = 2_000, missRevealMs = 1_000) }
        assertFailsWith<IllegalArgumentException> { Rules(sessionMs = 0) }
        assertFailsWith<IllegalArgumentException> { Rules(maxMultiplier = 0) }
        assertFailsWith<IllegalArgumentException> { Session(rules, deck, 3, 0) }
    }
}
