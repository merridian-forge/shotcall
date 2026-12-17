package shotcall.game

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class DuelRecord(
    val player1Score: Int,
    val player2Score: Int,
    val winner: Int, // 0 for draw, 1 for p1, 2 for p2
    val at: Long,
    /** Stable identifier to avoid duplicates during sync/merges. */
    val id: String = "",
    // A reference to a shipped lesson, never a player's call or response time.
    val clockRecap: DuelClockRecap? = null,
)

@Serializable
data class DuelClockRecap(val scenarioId: String, val roundNumber: Int)

@Serializable
data class TournamentState(
    val board: List<Entry> = emptyList(),
    val recentDuels: List<DuelRecord> = emptyList()
) {
    fun withEntry(entry: Entry): TournamentState {
        val allEntries = (board + entry)
        return copy(board = Leaderboard.of(allEntries).entries.take(CAPACITY))
    }

    fun withDuel(duel: DuelRecord): TournamentState {
        val allDuels = (listOf(duel) + recentDuels)
            .associateBy { if (it.id.isNotEmpty()) it.id else "${it.at}-${it.player1Score}-${it.player2Score}" }
            .values
            .sortedByDescending { it.at }
            .take(RECENT_DUELS_COUNT)
        return copy(recentDuels = allDuels)
    }

    fun merge(other: TournamentState): TournamentState {
        val combinedBoard = (board + other.board)
        val combinedDuels = (recentDuels + other.recentDuels)
            .associateBy { if (it.id.isNotEmpty()) it.id else "${it.at}-${it.player1Score}-${it.player2Score}" }
            .values
            .sortedByDescending { it.at }
            .take(RECENT_DUELS_COUNT)

        return TournamentState(
            board = Leaderboard.of(combinedBoard).entries.take(CAPACITY),
            recentDuels = combinedDuels
        )
    }

    fun encode(): String = Json.encodeToString(serializer(), this)

    companion object {
        const val CAPACITY = 100
        const val RECENT_DUELS_COUNT = 10

        fun decode(text: String?): TournamentState = try {
            if (text.isNullOrBlank()) TournamentState()
            else Json.decodeFromString(serializer(), text)
        } catch (_: Throwable) {
            TournamentState()
        }
    }
}
