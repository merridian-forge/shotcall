package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import shotcall.game.Deck
import shotcall.game.Presentation

class DeckTest {
    private val scenarios = List(10) { scenario("s$it", best = it % 3, difficulty = 1 + it % 3) }

    @Test
    fun everyScenarioComesOnceBeforeAnyComesBack() {
        val deck = Deck(scenarios, seed = 42)
        repeat(4) { cycle ->
            val ids = List(deck.size) { deck.at(cycle * deck.size + it).scenario.id }
            assertEquals(scenarios.map { it.id }.toSet(), ids.toSet())
        }
    }

    @Test
    fun sameSeedGivesTheSameOrderAndAnotherSeedDoesNot() {
        fun ids(seed: Long) = Deck(scenarios, seed).let { deck -> List(30) { deck.at(it).scenario.id to deck.at(it).order } }
        assertEquals(ids(5), ids(5))
        assertNotEquals(ids(5), ids(6))
    }

    @Test
    fun orderDoesNotDependOnHowTheDeckIsRead() {
        val forward = Deck(scenarios, 9).let { deck -> List(25) { deck.at(it) } }
        val jumping = Deck(scenarios, 9).let { deck -> listOf(24, 3, 17, 0).map { deck.at(it) } }
        assertEquals(listOf(24, 3, 17, 0).map { forward[it] }, jumping)
    }

    @Test
    fun firstSituationsAreEasyOnes() {
        repeat(20) { seed ->
            val deck = Deck(scenarios, seed.toLong())
            assertTrue(List(3) { deck.at(it).scenario.difficulty }.all { it == 1 })
        }
    }

    @Test
    fun sameScenarioNeverComesTwiceInARow() {
        repeat(50) { seed ->
            val deck = Deck(scenarios.take(3), seed.toLong())
            val ids = List(60) { deck.at(it).scenario.id }
            assertTrue(ids.zipWithNext().none { (a, b) -> a == b }, "seed $seed")
        }
    }

    @Test
    fun rightCallMovesBetweenSlots() {
        val deck = Deck(scenarios, 3)
        assertEquals(setOf(0, 1, 2), List(40) { deck.at(it).bestSlot }.toSet())
    }

    @Test
    fun presentationKeepsTheRightCallAttachedToItsText() {
        val s = scenario("a", best = 2)
        val shown = Presentation(s, listOf(2, 0, 1))
        assertEquals(listOf("Leave", "Go now", "Wait"), shown.calls)
        assertEquals(0, shown.bestSlot)
        assertFailsWith<IllegalArgumentException> { Presentation(s, listOf(0, 0, 1)) }
    }

    @Test
    fun deckOfOneScenarioStillWorks() {
        val deck = Deck(scenarios.take(1), 1)
        assertEquals("s0", deck.at(5).scenario.id)
        assertFailsWith<IllegalArgumentException> { Deck(emptyList(), 1) }
    }
}
