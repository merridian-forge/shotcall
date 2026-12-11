package shotcall.ui

import org.w3c.dom.HTMLElement
import shotcall.game.Entry
import shotcall.game.Leaderboard

/** Sound and fullscreen buttons shared by the screens outside a run. Returns a function that refreshes their labels. */
fun HTMLElement.utilityButtons(app: App): () -> Unit {
    lateinit var label: HTMLElement
    fun describe() = if (app.store.muted) "Sound off" else "Sound on"
    val refresh = { label.textContent = describe() }
    add("div", "utility") {
        button("ghost", onPress = {
            app.toggleMute()
            refresh()
        }) {
            label = add("span", text = describe())
            add("kbd", text = "M")
        }
        button("ghost", onPress = app::toggleFullscreen) {
            add("span", text = "Full screen")
            add("kbd", text = "F")
        }
    }
    return refresh
}

/** Handles the keys every screen outside a run understands. */
fun utilityKey(app: App, code: String, refresh: () -> Unit = {}): Boolean = when (code) {
    "KeyM" -> {
        app.toggleMute()
        refresh()
        true
    }
    "KeyF" -> {
        app.toggleFullscreen()
        true
    }
    else -> false
}

/** A ranked list of runs. [highlight] marks the run that was just played. */
fun HTMLElement.scoreList(board: Leaderboard, count: Int, highlight: Entry? = null, empty: String) {
    val rows = board.top(count)
    if (rows.isEmpty()) {
        add("p", "board-empty", empty)
        return
    }
    add("ol", "board-list") {
        rows.forEachIndexed { index, entry ->
            add("li", if (entry == highlight) "is-you" else "") {
                add("span", "rank", (index + 1).toString())
                add("span", "tag", entry.name)
                add("span", "detail", "${entry.correct}/${entry.answered} right")
                add("span", "points", entry.score.grouped())
            }
        }
    }
}
