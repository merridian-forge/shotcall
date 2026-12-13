package shotcall.ui

import org.w3c.dom.HTMLElement
import shotcall.game.RoundReview
import shotcall.game.chooseClockFlip

/** Optional and untimed. Nothing here can submit a score or affect the next visitor's run. */
internal fun HTMLElement.clockFlip(app: App, rounds: List<RoundReview>, standalone: Boolean = false) {
    val card = chooseClockFlip(app.map, app.scenarios, rounds) ?: return
    add(if (standalone) "section" else "details", "clock-flip") {
        if (standalone) setAttribute("aria-label", "Try Clock Flip practice")
        else add("summary") {
            add("span", "flip-title", "Clock Flip")
            add("span", "flip-subtitle", "One fact changes")
        }
        add("div", "flip-body") {
            add("div", "flip-intro") {
                if (!standalone) add("p", "eyebrow", card.roundNumber?.let { "From your run · Round $it" } ?: "Training round · not from your run")
                add("h3", text = "Would you change your call?")
                add("p", text = card.situation)
            }
            add("div", "flip-times") {
                add("div") {
                    add("span", "chip-label", "Original clock")
                    add("strong", text = "${card.scenario.clock} s")
                }
                add("div", "flip-changed") {
                    add("span", "chip-label", "Changed clock")
                    add("strong", text = "${card.changedSeconds} s")
                }
            }
            val question = add("div", "flip-question") {
                if (standalone) add("p", "flip-clue",
                    "Map: walk ${card.route.seconds} s · ${card.objective} ${card.actionSeconds} s")
                else add("p", "hint", "Same positions. New clock. Which call works now? No effect on your score.")
            }
            val choices = question.add("div", "flip-choices") {
                setAttribute("role", "group")
                setAttribute("aria-label", "Choose a call for the changed clock")
            }
            val result = add("div", "flip-result") { setAttribute("aria-live", "polite") }
            card.choices.forEach { choice ->
                choices.button("ghost", choice, onPress = {
                    result.clear()
                    result.add("h4", if (choice == card.bestCall) "flip-right" else "flip-rethink",
                        if (choice == card.bestCall) "Good call" else "Reconsider the clock")
                    result.add("p", text = "Best call now: ${card.bestCall}")
                    result.add("p", "flip-budget",
                        "${card.route.seconds} s travel + ${card.actionSeconds} s to ${card.objective} = ${card.requiredSeconds} s needed")
                    val scale = maxOf(card.requiredSeconds, card.changedSeconds) + 2
                    result.add("div", "flip-track") {
                        setAttribute("aria-hidden", "true")
                        fun percent(seconds: Int) = "${100.0 * seconds / scale}%"
                        add("span", "flip-travel") { style.width = percent(card.route.seconds) }
                        add("span", "flip-action") {
                            style.left = percent(card.route.seconds)
                            style.width = percent(card.actionSeconds)
                        }
                        add("span", "flip-deadline") { style.left = percent(card.changedSeconds) }
                    }
                    result.add("p", "hint", "White mark: changed clock. Travel: cyan. Objective: amber.")
                    result.add("p", text = card.routeNames.joinToString(" → "))
                    val margin = card.changedSeconds - card.requiredSeconds
                    result.add("p", text = if (margin > 0) "$margin s left after the objective in an uncontested run."
                        else "${-margin} s short even without opposition.")
                    result.add("p", text = "At ${card.scenario.clock} s: ${card.originalCall}")
                    result.add("p", "hint", card.coaching)
                    choices.querySelectorAll("button").let { nodes ->
                        for (i in 0 until nodes.length) {
                            (nodes.item(i) as? HTMLElement)?.setAttribute("aria-pressed", (card.choices[i] == choice).toString())
                        }
                    }
                }).also { it.setAttribute("aria-pressed", "false") }
            }
        }
    }
}
