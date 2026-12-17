package shotcall.ui

import org.w3c.dom.HTMLElement
import shotcall.game.ClockFlip
import shotcall.game.RoundReview
import shotcall.game.clockFlipPractice
import shotcall.game.chooseClockFlip

/** Optional and untimed. Nothing here can submit a score or affect the next visitor's run. */
internal fun HTMLElement.clockFlip(app: App, rounds: List<RoundReview>, standalone: Boolean = false) {
    val cards = if (standalone) clockFlipPractice(app.map, app.scenarios)
        else listOfNotNull(chooseClockFlip(app.map, app.scenarios, rounds))
    if (cards.isEmpty()) return
    add(if (standalone) "section" else "details", "clock-flip") {
        if (standalone) setAttribute("aria-label", "Free call practice")
        else add("summary") {
            add("span", "flip-title", "Clock Flip")
            add("span", "flip-subtitle", "One fact changes")
        }
        val cardSlot = add("div", "flip-card-slot")
        fun show(index: Int, focus: Boolean) {
            cardSlot.clear()
            cardSlot.renderClockCard(cards[index], standalone, index, cards.size,
                if (standalone && cards.size > 1) ({ show((index + 1) % cards.size, true) }) else null,
                focus)
        }
        show(0, false)
    }
}

private fun HTMLElement.renderClockCard(
    card: ClockFlip,
    standalone: Boolean,
    index: Int,
    count: Int,
    next: (() -> Unit)?,
    focus: Boolean,
) {
    lateinit var heading: HTMLElement
    add("div", "flip-body") {
        add("div", "flip-intro") {
            if (!standalone) add("p", "eyebrow", card.roundNumber?.let { "From your run · Round $it" } ?: "Training round · not from your run")
            if (standalone) {
                add("div", "flip-heading-row") {
                    heading = add("h3", text = "${card.changedSeconds} s left. Your call?") {
                        tabIndex = -1
                        setAttribute("aria-describedby", "flip-practice-counter")
                    }
                    add("span", "flip-counter", "${index + 1}/$count") {
                        id = "flip-practice-counter"
                        setAttribute("role", "note")
                        setAttribute("aria-label", "Situation ${index + 1} of $count")
                    }
                }
            } else heading = add("h3", text = "Would you change your call?")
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
                "${card.changedSeconds} s left · walk ${card.route.seconds} s + ${card.objective} ${card.actionSeconds} s")
            else add("p", "hint", "Same positions. New clock. Which call works now? No effect on your score.")
        }
        val choices = question.add("div", "flip-choices") {
            setAttribute("role", "group")
            setAttribute("aria-label", "Choose a call for the changed clock")
        }
        val result = add("div", "flip-result") { setAttribute("aria-live", "polite") }
        val navigation = add("div", "flip-navigation") {
            hidden = true
            if (next != null) button("ghost", if (index + 1 < count) "Next situation" else "Replay practice", onPress = next)
        }
        card.choices.forEach { choice ->
            choices.button("ghost", choice, onPress = {
                result.clear()
                result.add("h4", if (choice == card.bestCall) "flip-right" else "flip-rethink",
                    if (choice == card.bestCall) "Good call" else "Reconsider the clock")
                result.add("p", text = "Best call now: ${card.bestCall}")
                result.add("p", "flip-budget",
                    "${card.route.seconds} s travel + ${card.actionSeconds} s to ${card.objective} = ${card.requiredSeconds} s needed")
                result.compareClocks(card)
                if (standalone) result.routeSteps(card)
                else result.add("p", text = card.routeNames.joinToString(" → "))
                if (standalone) {
                    result.add("details", "flip-detail") {
                        add("summary", text = "Why the call changes")
                        add("p", text = "At ${card.scenario.clock} s: ${card.originalCall}")
                        add("p", "hint", card.coaching)
                    }
                } else {
                    result.add("p", text = "At ${card.scenario.clock} s: ${card.originalCall}")
                    result.add("p", "hint", card.coaching)
                }
                if (next != null) navigation.hidden = false
                choices.querySelectorAll("button").let { nodes ->
                    for (i in 0 until nodes.length) {
                        (nodes.item(i) as? HTMLElement)?.setAttribute("aria-pressed", (card.choices[i] == choice).toString())
                    }
                }
            }).also { it.setAttribute("aria-pressed", "false") }
        }
    }
    if (focus) heading.focus()
}

/** Same journey and scale, two deadlines. The text states the comparison without color. */
internal fun HTMLElement.compareClocks(card: ClockFlip) {
    val scale = maxOf(card.requiredSeconds, card.scenario.clock, card.changedSeconds) + 2
    fun percent(seconds: Int) = "${100.0 * seconds / scale}%"
    add("div", "flip-comparison") {
        setAttribute("role", "group")
        setAttribute("aria-label", "Same route, two deadlines")
        val deadlines = listOf("Original clock" to card.scenario.clock, "Changed clock" to card.changedSeconds)
        for ((label, seconds) in deadlines) {
            val margin = seconds - card.requiredSeconds
            add("div", "flip-clock-row") {
                add("div", "flip-clock-label") {
                    add("span", text = "$label · $seconds s")
                    add("strong", if (margin > 0) "flip-right" else "flip-rethink", when {
                        margin > 0 -> "$margin s left"
                        margin < 0 -> "${-margin} s short"
                        else -> "No time left"
                    })
                }
                add("div", "flip-track") {
                    setAttribute("aria-hidden", "true")
                    add("span", "flip-travel") { style.width = percent(card.route.seconds) }
                    add("span", "flip-action") {
                        style.left = percent(card.route.seconds)
                        style.width = percent(card.actionSeconds)
                    }
                    add("span", "flip-deadline") { style.left = percent(seconds) }
                }
            }
        }
        add("p", "hint", "White marks: deadlines. Cyan: travel. Amber: objective. No opposition assumed.")
    }
}

private fun HTMLElement.routeSteps(card: ClockFlip) {
    add("section", "flip-route") {
        add("h5", text = "Read the route")
        add("ol", "flip-route-steps") {
            if (card.routeLegs.isEmpty()) add("li", "flip-route-leg", "Already on ${card.routeNames.first()}")
            card.routeLegs.forEach { leg ->
                add("li", "flip-route-leg") {
                    add("span", text = "${leg.from} → ${leg.to}")
                    add("strong", text = "${leg.seconds} s")
                }
            }
            add("li", "flip-route-leg flip-route-objective") {
                add("span", text = "${card.objective.replaceFirstChar { it.uppercase() }} the relay")
                add("strong", text = "${card.actionSeconds} s")
            }
        }
    }
}
