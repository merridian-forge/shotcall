package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/** The front page: what the game is, how to start, and the scores to beat. */
class TitleScreen(private val app: App) : Screen {
    private var idle: Int? = null
    private var refreshUtility: () -> Unit = {}
    private var allTime = false
    private lateinit var boardBody: HTMLElement
    private lateinit var tabs: List<HTMLElement>
    private lateinit var backdrop: MapView
    private var frame: Int? = null

    override val element: HTMLElement = el("main", "title") {
        // The map itself, laid flat behind the page like a planning table, playing situations to nobody.
        val table = add("canvas", "title-map") as HTMLCanvasElement
        table.setAttribute("aria-hidden", "true")
        backdrop = MapView(table, app.map, app.reducedMotion)
        add("section", "title-intro") {
            add("p", "eyebrow", if (app.boothMode) "Booth mode · Game sense, on the clock" else "Game sense, on the clock")
            add("h1", "wordmark", "Shotcall")
            add("p", "lede", "Read the map and decide what your team should do next. The relay is the objective your team arms or disarms.")
            add("ol", "steps") {
                step("${app.rules.sessionMs / 1000} s", "Play through a series of changing situations in one run.")
                step("${app.rules.decisionMs / 1000} s", "Choose the best of three calls. Tap a choice or use its number key.")
                step("×${app.rules.maxMultiplier}", "Get calls right in a row to score more. A wrong call resets your streak.")
            }
            add("div", "title-actions") {
                button("primary", onPress = { app.play(1) }) {
                    add("span", text = "Play solo")
                    add("kbd", text = "Enter")
                }
                button("ghost title-coach", "Try a call · No timer", onPress = app::showCoach)
                button("secondary title-duel", onPress = { app.play(2) }) {
                    add("span", text = "Duel, two players")
                    add("kbd", text = "D")
                }
                if (PeerLink.supported) button("secondary title-phones", onPress = app::pairPhones) {
                    add("span", text = "Duel on two phones")
                    add("kbd", text = "P")
                }
            }
            add("div", "booth-spectator-setup") {
                // Storage partitions can separate an embed from the board it opens as a top-level tab.
                // Keep the embedded game local: open the first-party stand without copying a run.
                val label = when {
                    app.embedded -> "Open standalone stand (new tab)"
                    app.publishesStandLive -> "Open live spectator board (new tab)"
                    else -> "Open stand mode (new tab)"
                }
                val help = when {
                    app.embedded -> "Live spectator isn't available from this embed. Open the stand, then start a new match there."
                    app.publishesStandLive -> "Open before playing. Keep the game visible on its screen. Live rounds and completed results stay in this browser."
                    else -> "Regular play doesn't broadcast live. Open stand mode to play with a second screen."
                }
                val target = when {
                    app.embedded -> "https://merridian-forge.github.io/shotcall/?booth=1"
                    app.publishesStandLive -> "?spectator=1"
                    else -> "?booth=1"
                }
                add("a", "arena-link", label) {
                    setAttribute("href", target)
                    setAttribute("target", "_blank")
                    setAttribute("rel", if (app.embedded) "noopener noreferrer" else "noopener")
                    setAttribute("aria-describedby", "arena-link-description")
                }
                add("p", "arena-link-description", help) {
                    id = "arena-link-description"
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
        frame = window.requestAnimationFrame(::animate)
    }

    /** Shows one situation after another on the table: first as it stands, then with the right call played out. */
    private fun animate(timeMs: Double) {
        val pool = app.scenarios
        if (pool.isNotEmpty()) {
            val slot = if (app.reducedMotion) 0 else (timeMs / SLOT_MS).toInt()
            val within = timeMs - slot * SLOT_MS
            val played = if (app.reducedMotion || within < SLOT_MS / 2) null else within - SLOT_MS / 2
            backdrop.draw(pool[slot % pool.size], timeMs, played)
        } else {
            backdrop.draw(null, timeMs)
        }
        frame = window.requestAnimationFrame(::animate)
    }

    override fun onKey(event: KeyboardEvent): Boolean = when (event.code) {
        "Enter", "NumpadEnter", "Space" -> {
            // Keep native activation for buttons and links, including the spectator shortcut.
            val active = window.document.activeElement?.tagName
            if (active == "BUTTON" || active == "A") false else {
                app.play(1)
                true
            }
        }
        "KeyD" -> {
            app.play(2)
            true
        }
        "KeyP" -> PeerLink.supported.also { if (it) app.pairPhones() }
        else -> utilityKey(app, event.code, refreshUtility)
    }

    override fun onActivity(): Unit = rest()

    override fun dispose() {
        idle?.let(window::clearTimeout)
        idle = null
        frame?.let(window::cancelAnimationFrame)
        frame = null
    }

    /** Restarts the wait before the game starts playing by itself. */
    private fun rest() {
        idle?.let(window::clearTimeout)
        idle = if (app.boothMode) window.setTimeout({ app.play(1, demo = true) }, IDLE_MS) else null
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
        const val SLOT_MS = 5_000.0
    }
}
