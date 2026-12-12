package shotcall.game

import kotlinx.serialization.Serializable

/** Running totals of one player. */
@Serializable
data class PlayerScore(
    val score: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val correct: Int = 0,
    val answered: Int = 0,
    val id: String = "",
)

/** A call made by a player: the slot picked on screen and when, in session time. */
data class Call(val slot: Int, val atMs: Long)

/** What one player got out of a situation. [call] is null when the player let the clock run out. */
data class Outcome(val call: Call?, val correct: Boolean, val points: Int, val speedBonus: Boolean)

/** One scored situation, in presentation order. Null outcomes were cut short by the session clock. */
data class RoundReview(
    val number: Int, val presentation: Presentation, val startedAt: Long, val players: List<Outcome?>,
)

sealed interface Phase {
    /** A situation is on screen and the decision clock runs until [deadline]. */
    data class Deciding(val number: Int, val presentation: Presentation, val startedAt: Long, val deadline: Long, val calls: Map<Int, Call>) : Phase

    /** The right call is shown until [endsAt]. */
    data class Reveal(val number: Int, val presentation: Presentation, val outcomes: List<Outcome>, val endsAt: Long) : Phase

    data object Finished : Phase
}

/**
 * One timed run of situations for one or two players.
 *
 * The session owns no clock. The caller passes the current time to [call] and [advance], which makes a run
 * repeatable: the same deck, the same calls at the same times always give the same scores.
 */
class Session(val rules: Rules, private val deck: Deck, val playerCount: Int, val startedAt: Long, ids: List<String> = emptyList()) {
    init {
        require(playerCount in 1..2) { "a session is for one or two players" }
    }

    val endsAt: Long = startedAt + rules.sessionMs

    var phase: Phase = deciding(0, startedAt)
        private set

    private val totals = MutableList(playerCount) { index ->
        PlayerScore(id = ids.getOrElse(index) { "" })
    }
    val scores: List<PlayerScore> get() = totals.toList()

    private val rounds = mutableListOf<RoundReview>()
    val review: List<RoundReview> get() = rounds.toList()

    val finished: Boolean get() = phase is Phase.Finished

    fun remainingMs(now: Long): Long = (endsAt - now).coerceIn(0, rules.sessionMs)

    /**
     * Records the call of [player]. Returns false when it does not count: wrong phase, second call
     * on the same situation, unknown slot, or the decision clock already ran out.
     */
    fun call(player: Int, slot: Int, now: Long): Boolean {
        require(player in 0 until playerCount) { "unknown player $player" }
        val displayed = phase
        advance(now)
        val current = phase as? Phase.Deciding ?: return false
        if (current !== displayed || now < current.startedAt) return false
        if (slot !in current.presentation.calls.indices || player in current.calls) return false
        val at = now
        val updated = current.copy(calls = current.calls + (player to Call(slot, at)))
        phase = updated
        if (updated.calls.size == playerCount) resolve(updated, at, missingIsWrong = true)
        return true
    }

    /** Moves the session forward to [now]: closes a situation whose clock ran out, starts the next one, ends the run. */
    fun advance(now: Long) {
        while (true) {
            when (val current = phase) {
                is Phase.Deciding -> {
                    if (now < current.deadline) return
                    val sessionOver = current.deadline >= endsAt
                    resolve(current, current.deadline, missingIsWrong = !sessionOver)
                    if (sessionOver) phase = Phase.Finished
                }
                is Phase.Reveal -> {
                    if (now < current.endsAt) return
                    phase = if (current.endsAt >= endsAt) Phase.Finished else deciding(current.number + 1, current.endsAt)
                }
                Phase.Finished -> return
            }
        }
    }

    private fun deciding(number: Int, at: Long): Phase.Deciding =
        Phase.Deciding(number, deck.at(number), at, minOf(at + rules.decisionMs, endsAt), emptyMap())

    /**
     * Scores a situation. With [missingIsWrong] a player without a call is counted wrong; without it
     * (the session clock cut the situation short) that player is simply left out.
     */
    private fun resolve(current: Phase.Deciding, at: Long, missingIsWrong: Boolean) {
        val best = current.presentation.bestSlot
        val fastestRight = current.calls.values.filter { it.slot == best }.minOfOrNull { it.atMs }
        val outcomes = List(playerCount) { player ->
            val call = current.calls[player]
            val total = totals[player]
            when {
                call == null && !missingIsWrong -> Outcome(null, correct = false, points = 0, speedBonus = false)
                call == null || call.slot != best -> {
                    totals[player] = total.copy(streak = 0, answered = total.answered + 1)
                    Outcome(call, correct = false, points = 0, speedBonus = false)
                }
                else -> {
                    val bonus = call.atMs == fastestRight
                    val points = rules.points(call.atMs - current.startedAt, total.streak, bonus)
                    val streak = total.streak + 1
                    totals[player] = total.copy(
                        score = total.score + points,
                        streak = streak,
                        bestStreak = maxOf(total.bestStreak, streak),
                        correct = total.correct + 1,
                        answered = total.answered + 1,
                    )
                    Outcome(call, correct = true, points = points, speedBonus = bonus)
                }
            }
        }
        val scored = outcomes.map { it.takeIf { outcome -> outcome.call != null || missingIsWrong } }
        if (scored.any { it != null }) rounds += RoundReview(current.number, current.presentation, current.startedAt, scored)
        phase = Phase.Reveal(current.number, current.presentation, outcomes, minOf(endsAt, at + rules.revealMs(outcomes.all { it.correct })))
    }
}
