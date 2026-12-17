package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent
import shotcall.game.Entry
import shotcall.game.PlayerScore
import shotcall.game.PlayerTag
import shotcall.game.DuelRecord
import shotcall.game.duelClockRecap
import shotcall.game.RoundReview

/** Returns to the title when nobody touches the machine for a while, so a booth never stays on a stale screen. */
internal class IdleExit(private val app: App, private val onExpire: () -> Unit = {}) {
    private var timer: Int? = null

    fun rest() {
        if (!app.boothMode) return
        stop()
        timer = window.setTimeout({
            onExpire()
            app.showTitle()
        }, IDLE_MS)
    }

    fun stop() {
        timer?.let(window::clearTimeout)
        timer = null
    }

    private companion object {
        const val IDLE_MS = 40_000
    }
}

private fun HTMLElement.stat(figure: String, label: String) {
    add("div", "stat") {
        add("span", "stat-figure", figure)
        add("span", "stat-label", label)
    }
}

private const val NORMAL_PLAY_URL = "https://merridian-forge.github.io/shotcall/"

private fun HTMLElement.phoneHandoff() {
    add("details", "stand-phone-handoff") {
        add("summary", text = "Play again on your phone")
        add("p", text = "Scan or open the link to start a new game. No score or name is carried over.")
        add("img", "stand-phone-qr") {
            setAttribute("src", "stand-play-qr.png")
            setAttribute("width", "144")
            setAttribute("height", "144")
            setAttribute("alt", "")
            setAttribute("loading", "lazy")
        }
        add("a", text = NORMAL_PLAY_URL) {
            setAttribute("href", NORMAL_PLAY_URL)
            setAttribute("target", "_blank")
            setAttribute("rel", "noopener noreferrer")
        }
    }
}

private fun PlayerScore.rightCalls(): String = "$correct of $answered"

/** End of a solo run: offer a signature, then show a rank only for a saved run. */
class ResultScreen(private val app: App, private val score: PlayerScore, rounds: List<RoundReview>?) : Screen {
    // At a booth, once the next visitor sees the title, a reload must not revive the last unsigned score.
    private val idle = IdleExit(app) { if (!finished) app.store.pendingScore = null }
    private val showPhone = app.publishesStandLive && rounds != null
    private var tag = ""
    private var finished = false
    private lateinit var slots: List<HTMLElement>
    private lateinit var body: HTMLElement
    private lateinit var outcomeHeading: HTMLElement
    private lateinit var resultStatus: HTMLElement
    private var saveNotice: HTMLElement? = null

    override val element: HTMLElement = el("main", "result") {
        add("section", "result-summary") {
            resultStatus = add("p", "eyebrow", "Run complete · Not saved yet")
            outcomeHeading = add("h1", "result-score", score.score.grouped()) {
                tabIndex = -1
                setAttribute("aria-label", "Solo result: ${score.score.grouped()} points")
            }
            add("div", "stats") {
                stat(score.rightCalls(), "right calls")
                stat(score.bestStreak.toString(), "best streak")
                stat("×${app.rules.multiplier(score.bestStreak - 1)}", "top multiplier")
            }
        }
        body = add("section", "result-body")
        if (rounds == null) {
            add("p", "hint", "This result was recovered after reload. Call-by-call review is unavailable.")
        } else {
            clockFlip(app, rounds)
            roundReview(rounds)
        }
    }

    init {
        if (score.score > 0) entry() else board(null)
        idle.rest()
    }

    // The timer replaces the play screen, so announce the new outcome by moving focus.
    internal fun focusOutcome() = outcomeHeading.focus()

    override fun onKey(event: KeyboardEvent): Boolean {
        val enter = event.code == "Enter" || event.code == "NumpadEnter"
        // A focused button handles Enter by itself; acting here as well would do the thing twice.
        if (enter && window.document.activeElement?.tagName in setOf("BUTTON", "SUMMARY", "A")) return false
        when {
            finished && enter -> app.play(1)
            finished && event.code == "Escape" -> app.showTitle()
            finished -> return false
            enter -> save()
            event.code == "Escape" -> board(null)
            event.code == "Backspace" -> type(tag.dropLast(1))
            event.key.length == 1 && PlayerTag.clean(event.key).isNotEmpty() -> type(tag + event.key)
            else -> return false
        }
        return true
    }

    override fun onActivity(): Unit = idle.rest()

    override fun dispose(): Unit = idle.stop()

    private fun entry() {
        body.clear()
        body.add("h2", text = "Sign the board")
        body.add("p", "hint", "Three letters or digits. Type them or tap them.")
        body.add("div", "tag-slots") {
            setAttribute("aria-label", "Your tag")
            slots = List(PlayerTag.LENGTH) { add("span", "tag-slot") }
        }
        body.add("div", "keys") {
            (('A'..'Z') + ('0'..'9')).forEach { symbol ->
                button("key", symbol.toString(), onPress = { tap(tag + symbol) })
            }
            button("key wide", "Delete", onPress = { tap(tag.dropLast(1)) })
        }
        body.add("div", "result-actions") {
            button("primary", onPress = ::save) {
                add("span", text = "Save score")
                add("kbd", text = "Enter")
            }
            button("ghost", onPress = { board(null) }) {
                add("span", text = "Skip")
                add("kbd", text = "Esc")
            }
        }
        type("")
        saveNotice = body.add("p", "hint").also { it.setAttribute("role", "status") }
        if (showPhone) body.phoneHandoff()
    }

    /** A tap on an on-screen key. Focus is given back so Enter keeps meaning "save". */
    private fun tap(next: String) {
        (window.document.activeElement as? HTMLElement)?.blur()
        type(next)
    }

    private fun type(next: String) {
        tag = PlayerTag.clean(next)
        slots.forEachIndexed { index, slot ->
            slot.textContent = tag.getOrNull(index)?.toString() ?: ""
            slot.toggle("is-next", index == tag.length)
        }
    }

    private fun save() {
        if (finished || tag.isEmpty()) return
        val entry = Entry(PlayerTag.final(tag), score.score, score.correct, score.answered, score.bestStreak, app.epochNow(), score.id)
        val committed = app.store.record(entry)
        if (committed == null) {
            saveNotice?.textContent = "Could not save this score on this device. Try again or skip."
            return
        }
        board(committed)
    }

    private fun board(mine: Entry?) {
        finished = true
        app.store.pendingScore = null
        val board = app.today().let { (from, until) -> app.store.soloBoardSnapshot().between(from, until) }
        val rank = mine?.let { board.rankOfSavedRun(it.id) }
        val outcome = when {
            rank != null -> "Score saved · Number $rank today"
            mine != null -> "Score saved · Not on today's ranked board"
            score.score <= 0 -> "Run complete · No score to save"
            else -> "Run complete · Score not saved"
        }
        resultStatus.textContent = outcome
        body.clear()
        val boardHeading = body.add("h2", text = "Today's board") {
            tabIndex = -1
            setAttribute("aria-label", "$outcome. Today's board.")
        }
        val highlighted = rank?.let { board.entries[it - 1] }
        body.scoreList(board, ROWS, highlight = highlighted, empty = "No saved scores today. The top spot is free.")
        body.add("div", "result-actions") {
            button("primary", onPress = { app.play(1) }) {
                add("span", text = "Play again")
                add("kbd", text = "Enter")
            }
            button("ghost", onPress = app::showTitle) {
                add("span", text = "Front page")
                add("kbd", text = "Esc")
            }
        }
        if (showPhone) body.phoneHandoff()
        // The form's submit/skip control has been removed. Keep focus with its outcome.
        boardHeading.focus()
    }

    private companion object {
        const val ROWS = 8
    }
}

/** End of a duel: who won, and the two runs side by side. */
class DuelResultScreen(private val app: App, private val scores: List<PlayerScore>, rounds: List<RoundReview>) : Screen {
    private val idle = IdleExit(app)
    private lateinit var outcomeHeading: HTMLElement

    override val element: HTMLElement = el("main", "result duel-result") {
        val (first, second) = scores
        add("section", "result-summary") {
            add("p", "eyebrow", "Duel complete")
            outcomeHeading = add(
                "h1", "result-headline",
                when {
                    first.score > second.score -> "Player 1 wins"
                    second.score > first.score -> "Player 2 wins"
                    else -> "Draw"
                },
            ) { tabIndex = -1 }
        }
        add("section", "duel-columns") {
            scores.forEachIndexed { index, score ->
                val other = scores[1 - index]
                add("div", "duel-column" + if (score.score > other.score) " is-winner" else "") {
                    add("h2", text = "Player ${index + 1}")
                    add("p", "duel-score", score.score.grouped())
                    add("div", "stats") {
                        stat(score.rightCalls(), "right calls")
                        stat(score.bestStreak.toString(), "best streak")
                    }
                }
            }
        }
        clockFlip(app, rounds)
        roundReview(rounds)
        add("div", "result-actions") {
            button("primary", onPress = { app.play(2) }) {
                add("span", text = "Rematch")
                add("kbd", text = "Enter")
            }
            button("ghost", onPress = app::showTitle) {
                add("span", text = "Front page")
                add("kbd", text = "Esc")
            }
        }
        if (app.publishesStandLive) phoneHandoff()
    }

    init {
        val (first, second) = scores
        val winner = when {
            first.score > second.score -> 1
            second.score > first.score -> 2
            else -> 0
        }
        val duelId = first.id.ifEmpty { app.store.generateId() }
        val record = DuelRecord(first.score, second.score, winner, app.epochNow(), duelId, duelClockRecap(app.map, rounds))
        if (!app.store.recordDuel(record)) {
            element.add("p", "hint", "This duel could not be saved on this device.").setAttribute("role", "status")
        }
        idle.rest()
    }

    internal fun focusOutcome() = outcomeHeading.focus()

    override fun onKey(event: KeyboardEvent): Boolean = when (event.code) {
        "Enter", "NumpadEnter" -> if (window.document.activeElement?.tagName in setOf("BUTTON", "SUMMARY", "A")) false else true.also { app.play(2) }
        "Escape" -> true.also { app.showTitle() }
        else -> false
    }

    override fun onActivity(): Unit = idle.rest()

    override fun dispose(): Unit = idle.stop()
}
