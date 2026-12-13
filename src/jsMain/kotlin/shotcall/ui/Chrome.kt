package shotcall.ui

import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLButtonElement
import shotcall.game.Entry
import shotcall.game.Leaderboard

/** Sound and fullscreen buttons shared by the screens outside a run. Returns a function that refreshes their labels. */
fun HTMLElement.utilityButtons(app: App): () -> Unit {
    lateinit var label: HTMLElement
    fun describe() = if (app.store.muted) "Sound off" else "Sound on"
    lateinit var music: HTMLButtonElement
    lateinit var musicLabel: HTMLElement
    val refresh: () -> Unit = {
        label.textContent = describe()
        music.setAttribute("aria-pressed", app.store.musicEnabled.toString())
        musicLabel.textContent = if (app.store.musicEnabled) "Music on" else "Music off"
        music.title = when {
            !app.store.musicEnabled -> "Enable background music during play"
            app.store.muted -> "Background music is enabled but Sound is off"
            else -> "Disable background music during play"
        }
    }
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
        music = button("ghost utility-music", onPress = {
            app.toggleMusic()
            refresh()
        }) {
            setAttribute("aria-label", "Music")
            musicLabel = add("span")
        }
    }
    refresh()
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
