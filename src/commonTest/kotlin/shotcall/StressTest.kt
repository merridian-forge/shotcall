package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import shotcall.game.Entry
import shotcall.game.Leaderboard
import shotcall.game.PlayerTag
import shotcall.game.TournamentState
import shotcall.game.DuelRecord

class StressTest {
    @Test
    fun simulate1000SessionsAndVerifyRobustness() {
        var board = Leaderboard.EMPTY
        val allEntries = mutableListOf<Entry>()

        // 1. Fill board to capacity and verify sorting
        for (i in 1..1000) {
            val entry = Entry(
                name = "P${i % 100}",
                score = (i * 137) % 10000,
                correct = 10, answered = 15, bestStreak = 5,
                at = i.toLong(),
                id = "id-$i"
            )
            allEntries.add(entry)
            board = board.add(entry)
        }

        assertEquals(Leaderboard.CAPACITY, board.entries.size, "Board should be at capacity")

        // 2. Verify sorting
        for (i in 0 until board.entries.size - 1) {
            assertTrue(board.entries[i].score >= board.entries[i+1].score, "Scores should be descending")
        }

        // 3. Verify idempotency (adding same entries again should change nothing)
        val initialSize = board.entries.size
        val firstEntry = board.entries[0]
        val boardAfterDup = board.add(firstEntry)
        assertEquals(initialSize, boardAfterDup.entries.size, "Adding duplicate ID should not increase size")
        assertEquals(firstEntry, boardAfterDup.entries[0], "Entry should remain same")

        // 4. Verify TournamentState merging and deduplication
        var tournament1 = TournamentState()
        var tournament2 = TournamentState()

        // Add overlapping and unique entries to two tournament states
        for (i in 1..50) {
            val entry = allEntries[i-1]
            tournament1 = tournament1.withEntry(entry)
        }
        for (i in 25..75) {
            val entry = allEntries[i-1]
            tournament2 = tournament2.withEntry(entry)
        }

        val merged = tournament1.merge(tournament2)
        // 1 to 75 = 75 unique entries
        assertEquals(75, merged.board.size, "Merged board should have 75 unique entries")

        // 5. Verify Duel deduplication
        val duel1 = DuelRecord(10, 5, 1, 1000L, "duel-1")
        val duel2 = DuelRecord(8, 8, 0, 1001L, "duel-2")
        val duel1Dup = DuelRecord(10, 5, 1, 1000L, "duel-1")

        var tDuels = TournamentState().withDuel(duel1).withDuel(duel2).withDuel(duel1Dup)
        assertEquals(2, tDuels.recentDuels.size, "Duels with same ID should be deduplicated")

        // 6. Large scale merge test
        var largeT1 = TournamentState()
        var largeT2 = TournamentState()
        for (i in 1..200) {
            largeT1 = largeT1.withEntry(allEntries[i])
            largeT2 = largeT2.withEntry(allEntries[i+100])
        }
        val largeMerged = largeT1.merge(largeT2)
        // Entries from index 1 to 300 (total 300 unique entries, but capacity is 100)
        assertEquals(TournamentState.CAPACITY, largeMerged.board.size, "Merged board should respect capacity")

        // 7. Test collision: same ID, different score
        val entryOrig = Entry("AAA", 100, 10, 10, 10, 1000L, "collision-1")
        val entryNew = Entry("AAA", 200, 20, 20, 20, 2000L, "collision-1")
        val boardCollision = Leaderboard.of(listOf(entryOrig, entryNew))
        assertEquals(1, boardCollision.entries.size)
        assertEquals(200, boardCollision.entries[0].score, "Newer entry with same ID should replace older one")
    }
}
