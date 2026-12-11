package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/** The front page: what the game is, how to start, and the scores to beat. */
class TitleScreen(private val app: App) : Screen {
    private var idle: Int? = null
    private var refreshUtility: () -> Unit = {}
    private var allTime = false
    private lateinit var boardBody: HTMLElement
    private lateinit var tabs: List<HTMLElement>

    override val element: HTMLElement = el("main", "title") {
        add("section", "title-intro") {
            add("p", "eyebrow", "Game sense, on the clock")
            add("h1", "wordmark", "Shotcall")
            add("p", "lede", "A round is falling apart and five players are waiting for one voice. Read the map, make the call.")
            add("ol", "steps") {
                step("${app.rules.sessionMs / 1000} s", "One run. Situations keep coming until the clock stops.")
                step("${app.rules.decisionMs / 1000} s", "For each call. Three options, one of them wins the round.")
                step("×${app.rules.maxMultiplier}", "Right calls in a row multiply the score. One wrong call resets it.")
            }
            add("div", "title-actions") {
                button("primary", onPress = { app.play(1) }) {
                    add("span", text = "Play solo")
                    add("kbd", text = "Enter")
                }
                button("secondary", onPress = { app.play(2) }) {
                    add("span", text = "Duel, two players")
                    add("kbd", text = "D")
                }
            }
            refreshUtility = utilityButtons(app)
        }
        add("aside", "board") {
            add("div", "board-head") {
                add("h2", text = "Scores to beat")
                add("div", "tabs") {
                    setAttribute("role", "group")
                    setAttribute("aria-label", "Period")
                    tabs = listOf(
                        button("tab", "Today", onPress = { period(false) }),
                        button("tab", "All time", onPress = { period(true) }),
                    )
                }
            }
            boardBody = add("div", "board-body")
        }
    }

    init {
        period(false)
        rest()
    }

    override fun onKey(event: KeyboardEvent): Boolean = when (event.code) {
        "Enter", "NumpadEnter", "Space" -> {
            // A focused button already reacts to these keys; starting here as well would start two runs.
            if (window.document.activeElement?.tagName == "BUTTON") false else {
                app.play(1)
                true
            }
        }
        "KeyD" -> {
            app.play(2)
            true
        }
        else -> utilityKey(app, event.code, refreshUtility)
    }

    override fun onActivity() = rest()

    override fun dispose() {
        idle?.let(window::clearTimeout)
        idle = null
    }

    /** Restarts the wait before the game starts playing by itself. */
    private fun rest() {
        idle?.let(window::clearTimeout)
        idle = window.setTimeout({ app.play(1, demo = true) }, IDLE_MS)
    }

    private fun period(all: Boolean) {
        allTime = all
        tabs[0].toggle("is-on", !all)
        tabs[1].toggle("is-on", all)
        tabs[0].setAttribute("aria-pressed", (!all).toString())
        tabs[1].setAttribute("aria-pressed", all.toString())
        val board = if (all) app.store.board else app.today().let { (from, until) -> app.store.board.between(from, until) }
        boardBody.clear()
        boardBody.scoreList(board, ROWS, empty = if (all) "No run yet on this machine." else "Nobody has played today. The top spot is free.")
    }

    private fun HTMLElement.step(figure: String, text: String) {
        add("li") {
            add("span", "figure", figure)
            add("span", text = text)
        }
    }

    private companion object {
        const val IDLE_MS = 20_000
        const val ROWS = 8
    }
}
