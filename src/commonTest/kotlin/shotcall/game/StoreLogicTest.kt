package shotcall.game

import shotcall.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StoreLogicTest {
    @Test
    fun testIdsAreGeneratedAtStart() {
        val rules = Rules()
        val deck = Deck(listOf(scenario("s1")), 1234L)
        val now = 1000L
        val ids = listOf("id-1", "id-2")
        val session = Session(rules, deck, 2, now, ids)

        assertEquals("id-1", session.scores[0].id)
        assertEquals("id-2", session.scores[1].id)
    }

    @Test
    fun testEntryEqualityWithId() {
        val entry1 = Entry("AAA", 100, 10, 10, 10, 1000L, "id-shared")
        val entry2 = Entry("AAA", 100, 10, 10, 10, 1000L, "id-shared")
        val entry3 = Entry("AAA", 100, 10, 10, 10, 1000L, "id-different")
        val entryNoId = Entry("AAA", 100, 10, 10, 10, 1000L, "")

        assertEquals(entry1, entry2, "Same ID should be equal")
        assertNotEquals(entry1, entry3, "Different ID should not be equal")
        assertNotEquals(entry1, entryNoId, "ID vs No ID should not be equal")
    }

    @Test
    fun testLeaderboardDeduplication() {
        val entry1 = Entry("AAA", 100, 10, 10, 10, 1000L, "id-1")
        val entry1Dup = Entry("AAA", 100, 10, 10, 10, 1000L, "id-1")
        val entry2 = Entry("BBB", 200, 20, 20, 20, 2000L, "id-2")

        val board = Leaderboard.of(listOf(entry1, entry1Dup, entry2))
        assertEquals(2, board.entries.size, "Should deduplicate by ID")
        assertEquals("id-2", board.entries[0].id)
        assertEquals("id-1", board.entries[1].id)
    }

    @Test
    fun testTiesRanking() {
        // Ties go to whoever set the score first (earlier 'at')
        val entry1 = Entry("AAA", 100, 10, 10, 10, 2000L, "id-1")
        val entry2 = Entry("BBB", 100, 10, 10, 10, 1000L, "id-2")

        val board = Leaderboard.of(listOf(entry1, entry2))
        assertEquals("id-2", board.entries[0].id, "Earlier 'at' should come first in tie")
        assertEquals("id-1", board.entries[1].id)
    }
}
