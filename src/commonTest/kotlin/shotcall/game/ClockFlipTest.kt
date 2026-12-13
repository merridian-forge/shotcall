package shotcall.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import shotcall.content.Library
import shotcall.model.Scenario

class ClockFlipTest {
    private val map = Library.map
    private val scenarios = Library.scenarios
    private fun scenario(id: String): Scenario = scenarios.single { it.id == id }

    @Test
    fun authoredCardsChangeTheDecisionUsingActualMapRules() {
        val expected = mapOf(
            "disarm-right-away" to Triple(3, 10, false),
            "already-won" to Triple(3, 10, true),
            "clock-wins-it" to Triple(6, 10, true),
            "retake-out-of-time" to Triple(8, 15, true),
        )
        val found = scenarios.mapNotNull { makeClockFlip(map, it) }
        assertEquals(expected.keys, found.map { it.scenario.id }.toSet())
        for (card in found) {
            val (walk, required, changed) = expected.getValue(card.scenario.id)
            assertEquals(walk, card.route.seconds)
            assertEquals(required, card.requiredSeconds)
            assertEquals(changed, card.possible)
            assertEquals(!changed, card.originalPossible)
            assertEquals(2, card.choices.distinct().size)
            assertTrue(card.bestCall in card.choices)
            assertTrue(card.originalCall in card.choices)
            assertEquals(card.route.zones.size, card.routeNames.size)
        }
        assertEquals(setOf(0, 1), found.map { it.choices.indexOf(it.bestCall) }.toSet())
    }

    @Test
    fun ruleChangeAndAmbiguousZeroBoundaryDoNotProduceMisleadingCards() {
        val s = scenario("already-won")
        assertNull(makeClockFlip(map, s.copy(clock = 10)))
        assertNull(makeClockFlip(map, s.copy(clock = 16)))
        assertNull(makeClockFlip(map.copy(rules = map.rules.copy(disarmSeconds = 12)), s))
        val modified = assertNotNull(makeClockFlip(map.copy(rules = map.rules.copy(disarmSeconds = 6)), s))
        assertEquals(9, modified.requiredSeconds)
    }

    @Test
    fun prefersAnsweredMissThenAnsweredRoundAndLabelsTrainingFallback() {
        val hit = review("already-won", 0, true)
        val missed = review("retake-out-of-time", 5, false)
        val noInput = missed.copy(players = listOf(Outcome(null, false, 0, false), null))
        assertEquals(6, assertNotNull(chooseClockFlip(map, scenarios, listOf(hit, missed))).roundNumber)
        assertEquals(1, assertNotNull(chooseClockFlip(map, scenarios, listOf(noInput, hit))).roundNumber)
        val fallback = assertNotNull(chooseClockFlip(map, scenarios, listOf(noInput)))
        assertNull(fallback.roundNumber)
        assertEquals("disarm-right-away", fallback.scenario.id)
        assertFalse(fallback.possible)
    }

    private fun review(id: String, number: Int, correct: Boolean): RoundReview {
        val s = scenario(id)
        val slot = if (correct) s.best else (s.best + 1) % s.calls.size
        return RoundReview(number, Presentation(s, s.calls.indices.toList()), 0,
            listOf(Outcome(Call(slot, 350), correct, 0, false), null))
    }
}
