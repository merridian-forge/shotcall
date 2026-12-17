package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import shotcall.game.Entry
import shotcall.game.Leaderboard
import shotcall.game.PlayerTag

class LeaderboardTest {
    private fun entry(name: String, score: Int, at: Long = 0) = Entry(name, score, correct = 5, answered = 8, bestStreak = 3, at = at)

    @Test
    fun bestScoreComesFirstAndTiesGoToTheEarlierRun() {
        val board = Leaderboard.EMPTY.add(entry("BBB", 500, at = 20)).add(entry("AAA", 900, at = 30)).add(entry("CCC", 500, at = 10))
        assertEquals(listOf("AAA", "CCC", "BBB"), board.entries.map { it.name })
        assertEquals(1, board.rankOf(1_000))
        assertEquals(2, board.rankOf(900))
        assertEquals(4, board.rankOf(500))
        assertEquals(4, board.rankOf(10))
    }

    @Test
    fun ranksOnlySavedIdsInActualBoardOrderAndDateWindow() {
        val firstTie = entry("ONE", 500, at = 100).copy(id = "first")
        val secondTie = entry("TWO", 500, at = 200).copy(id = "second")
        val board = Leaderboard.of(listOf(secondTie, firstTie, entry("TOP", 900, 200).copy(id = "top")))
        assertEquals(2, board.rankOfSavedRun("first"))
        assertEquals(3, board.rankOfSavedRun("second"))
        assertEquals(2, board.between(200, 201).rankOfSavedRun("second"))
        assertNull(board.between(200, 201).rankOfSavedRun("first"))
        assertNull(board.rankOfSavedRun("unsigned"))
        assertNull(board.rankOfSavedRun(""))
    }

    @Test
    fun aSavedRunOutsideCapacityHasNoDisplayedRank() {
        val outside = entry("OUT", 1).copy(id = "outside")
        val higher = List(Leaderboard.CAPACITY) { entry("IN", it + 2).copy(id = "inside-$it") }
        assertNull(Leaderboard.of(higher + outside).rankOfSavedRun(outside.id))
    }

    @Test
    fun boardKeepsOnlyItsCapacity() {
        val board = Leaderboard.of(List(Leaderboard.CAPACITY + 30) { entry("AAA", it) })
        assertEquals(Leaderboard.CAPACITY, board.entries.size)
        assertEquals(Leaderboard.CAPACITY + 29, board.entries.first().score)
    }

    @Test
    fun dayViewKeepsOnlyRunsOfThatDay() {
        val board = Leaderboard.of(listOf(entry("OLD", 900, at = 99), entry("NEW", 300, at = 100), entry("END", 100, at = 200)))
        assertEquals(listOf("NEW"), board.between(100, 200).entries.map { it.name })
    }

    @Test
    fun storedBoardSurvivesARoundTrip() {
        val board = Leaderboard.of(listOf(entry("ZED", 1_200, at = 5), entry("AMY", 700, at = 6)))
        assertEquals(board.entries, Leaderboard.decode(board.encode()).entries)
    }

    @Test
    fun brokenOrHostileStorageGivesACleanBoard() {
        assertTrue(Leaderboard.decode(null).entries.isEmpty())
        assertTrue(Leaderboard.decode("").entries.isEmpty())
        assertTrue(Leaderboard.decode("{not json").entries.isEmpty())
        assertTrue(Leaderboard.decode("""{"name":"AAA"}""").entries.isEmpty())
        assertTrue(Leaderboard.decode("""[{"name":"AAA","score":"lots"}]""").entries.isEmpty())
        val entry = Leaderboard.decode("""[{"name":"<img src=x onerror=alert(1)>","score":-4,"correct":99,"answered":7,"bestStreak":50,"at":-1,"extra":true}]""").entries.single()
        assertEquals(Entry("IMG", 0, 7, 7, 7, 0), entry)
    }

    @Test
    fun tagsAreThreeCleanCharacters() {
        assertEquals("JUA", PlayerTag.clean("juan!"))
        assertEquals("A1", PlayerTag.clean(" a-1 "))
        assertEquals("", PlayerTag.clean("éß<>"))
        assertEquals("AB-", PlayerTag.final("ab"))
        assertEquals("---", PlayerTag.final(""))
        assertEquals("AB-", PlayerTag.final(PlayerTag.final("ab")))
    }

    @Test
    fun unwelcomeTagsAreReplaced() {
        assertEquals(PlayerTag.PLACEHOLDER, PlayerTag.final("fuk"))
        assertEquals(PlayerTag.PLACEHOLDER, PlayerTag.final("a55"))
        assertEquals("ACE", PlayerTag.final("ace"))
    }
}
