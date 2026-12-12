package shotcall.ui

import org.w3c.dom.HTMLElement
import shotcall.game.RoundReview

/** An optional, untimed debrief. Both seats see the same shuffled choices they played. */
fun HTMLElement.roundReview(rounds: List<RoundReview>) {
    if (rounds.isEmpty()) return
    add("details", "round-review") {
        add("summary", text = "Review your calls · ${rounds.size} rounds")
        val content = add("section", "review-content") { setAttribute("aria-live", "polite") }
        val controls = add("div", "result-actions")
        var index = rounds.indexOfFirst { round -> round.players.any { it?.correct == false } }.coerceAtLeast(0)
        fun showRound() {
            val round = rounds[index]
            val scenario = round.presentation.scenario
            content.clear()
            content.add("p", "eyebrow", "Round ${round.number + 1} · ${scenario.side.name.lowercase()} · ${clock(scenario.clock)}")
            content.add("h3", text = scenario.prompt)
            round.players.forEachIndexed { player, outcome ->
                val label = if (round.players.size == 1) "Your call" else "Player ${player + 1}"
                content.add("div", "review-pick") {
                    add("span", "chip-label", label)
                    val call = outcome?.call
                    when {
                        outcome == null -> add("span", text = "Run ended before a call was due")
                        call == null -> add("span", text = "Time ran out")
                        else -> {
                            add("strong", text = round.presentation.calls[call.slot])
                            add("span", if (outcome.correct) "review-right" else "review-wrong",
                                "${if (outcome.correct) "Correct" else "Miss"} · ${call.atMs - round.startedAt} ms · +${outcome.points}")
                        }
                    }
                }
            }
            content.add("p", "review-answer", "Best call · ${scenario.calls[scenario.best]}")
            content.add("p", text = scenario.why)
        }
        lateinit var refresh: () -> Unit
        val prev = controls.button("ghost", "Previous round", onPress = { if (index > 0) { index--; refresh() } })
        val next = controls.button("ghost", "Next round", onPress = { if (index < rounds.lastIndex) { index++; refresh() } })
        refresh = {
            showRound()
            prev.disabled = index == 0
            next.disabled = index == rounds.lastIndex
        }
        refresh()
    }
}
