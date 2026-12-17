package shotcall.game

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class Entry(
    val name: String,
    val score: Int,
    val correct: Int,
    val answered: Int,
    val bestStreak: Int,
    /** When the run ended, in milliseconds since the epoch. */
    val at: Long,
    /** Stable identifier to avoid duplicates during sync/merges. */
    val id: String = ""
)

/** Player tags are three characters, arcade style: quick to type in a queue and easy to keep clean. */
object PlayerTag {
    const val LENGTH = 3
    const val PLACEHOLDER = "AAA"
    private val blocked = setOf("ASS", "CUM", "FAG", "FUK", "FUC", "FCK", "KKK", "NIG", "SEX", "TIT", "KYS", "CNT", "DIK", "DIC", "COK", "VAG", "HOE", "NAZ")

    /** Keeps letters and digits, upper-cased, cut to [LENGTH]. */
    fun clean(raw: String): String = raw.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.take(LENGTH).uppercase()

    /** The tag that goes on the board: cleaned, padded, and replaced when it spells something unwelcome. */
    fun final(raw: String): String {
        val tag = clean(raw).padEnd(LENGTH, '-')
        val spelled = tag.replace('0', 'O').replace('1', 'I').replace('3', 'E').replace('4', 'A').replace('5', 'S')
        return if (spelled in blocked) PLACEHOLDER else tag
    }
}

/** The scores of one machine, best first. Ties go to whoever set the score first. */
class Leaderboard private constructor(val entries: List<Entry>) {
    fun add(entry: Entry): Leaderboard = of(entries + sane(entry))

    fun top(count: Int): List<Entry> = entries.take(count)

    /** Entries whose run ended in [from] (included) to [until] (excluded), best first. */
    fun between(from: Long, until: Long): Leaderboard = Leaderboard(entries.filter { it.at in from until until })

    /** Rank a score would take on this board, starting at 1. */
    fun rankOf(score: Int): Int = entries.count { it.score >= score } + 1

    /** The displayed position of one recorded run, using exactly the board's sorted order. */
    fun rankOfSavedRun(id: String): Int? {
        if (id.isEmpty()) return null
        val index = entries.indexOfFirst { it.id == id }
        return if (index >= 0) index + 1 else null
    }

    fun encode(): String = json.encodeToString(ListSerializer(Entry.serializer()), entries)

    companion object {
        const val CAPACITY = 200
        private val json = Json { ignoreUnknownKeys = true }
        private val order = compareByDescending<Entry> { it.score }.thenBy { it.at }

        val EMPTY: Leaderboard = Leaderboard(emptyList())

        fun of(entries: List<Entry>): Leaderboard {
            val distinctEntries = entries.map(::sane)
                .associateBy { if (it.id.isNotEmpty()) it.id else "${it.name}-${it.at}-${it.score}" }
                .values
                .sortedWith(order)
                .take(CAPACITY)
            return Leaderboard(distinctEntries)
        }

        /** Reads a stored board. Anything unreadable gives an empty board rather than a broken game. */
        fun decode(text: String?): Leaderboard {
            if (text.isNullOrBlank()) return EMPTY
            return try {
                of(json.decodeFromString(ListSerializer(Entry.serializer()), text))
            } catch (_: SerializationException) {
                EMPTY
            } catch (_: IllegalArgumentException) {
                EMPTY
            }
        }

        private fun sane(entry: Entry): Entry {
            val answered = entry.answered.coerceIn(0, MAX_ANSWERS)
            val correct = entry.correct.coerceIn(0, answered)
            return entry.copy(
                name = PlayerTag.final(entry.name),
                score = entry.score.coerceIn(0, MAX_SCORE),
                answered = answered,
                correct = correct,
                bestStreak = entry.bestStreak.coerceIn(0, correct),
                at = entry.at.coerceAtLeast(0),
            )
        }

        private const val MAX_ANSWERS = 1_000
        private const val MAX_SCORE = 99_999
    }
}
