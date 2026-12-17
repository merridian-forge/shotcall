package shotcall.ui

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import shotcall.game.PlayerScore
import shotcall.game.RoundReview
import shotcall.game.Rules
import shotcall.model.GameMap
import shotcall.model.Scenario

interface Screen {
    val element: HTMLElement

    /** Returns true when the key was used. */
    fun onKey(event: KeyboardEvent): Boolean = false

    /** Any key press or pointer press, whether or not it was used. */
    fun onActivity() {}

    fun onHidden() {}

    fun dispose() {}
}

/** Owns the page: shows one screen at a time and routes keyboard and pointer input to it. */
class App(private val root: HTMLElement, val map: GameMap, val scenarios: List<Scenario>) {
    val boothMode: Boolean = window.location.search.removePrefix("?").split("&").any { it == "booth=1" }
    val spectatorMode: Boolean = window.location.search.removePrefix("?").split("&").any { it == "spectator=1" }
    val embedded: Boolean = window.asDynamic().self !== window.asDynamic().top
    val publishesStandLive: Boolean = boothMode && !embedded
    val rules = Rules()
    val store = Store()
    val sound = Sound({ store.muted }, { store.musicEnabled })
    val reducedMotion: Boolean = window.matchMedia("(prefers-reduced-motion: reduce)").matches

    private var screen: Screen? = null

    fun start() {
        document.addEventListener("keydown", ::keyDown)
        document.addEventListener("pointerdown", { _: Event ->
            if (!spectatorMode) sound.unlock()
            screen?.onActivity()
        })
        document.addEventListener("visibilitychange", { _: Event ->
            if (document.asDynamic().hidden == true) {
                sound.stopMusic()
                screen?.onHidden()
            }
        })
        window.addEventListener("pagehide", { _: Event -> sound.stopMusic() })

        val pending = store.pendingScore
        if (spectatorMode) {
            showSpectator()
        } else if (pending != null) {
            try {
                val score = Json.decodeFromString(PlayerScore.serializer(), pending)
                if (store.savedEntry(score.id) != null) {
                    store.pendingScore = null
                    showTitle()
                } else {
                    showResult(score, null)
                }
            } catch (_: Throwable) {
                showTitle()
            }
        } else {
            showTitle()
        }
    }

    fun showTitle(): Unit = show(TitleScreen(this))

    fun showSpectator(): Unit = show(SpectatorScreen(this))

    fun play(players: Int, demo: Boolean = false): Unit = show(PlayScreen(this, players, demo))

    fun showCoach() {
        val coach = CoachScreen(this)
        show(coach)
        coach.focus()
    }

    fun leaveDuel() {
        showTitle()
        (root.querySelector(".title-duel") as? HTMLElement)?.focus()
    }

    fun leaveCoach() {
        showTitle()
        (root.querySelector(".title-coach") as? HTMLElement)?.focus()
    }

    fun showResult(score: PlayerScore, rounds: List<RoundReview>?) {
        val result = ResultScreen(this, score, rounds)
        show(result)
        result.focusOutcome()
    }

    fun showDuelResult(scores: List<PlayerScore>, rounds: List<RoundReview>) {
        val result = DuelResultScreen(this, scores, rounds)
        show(result)
        result.focusOutcome()
    }

    fun toggleMute() {
        store.muted = !store.muted
        if (store.muted) sound.stopMusic()
    }

    fun toggleMusic() {
        store.musicEnabled = !store.musicEnabled
        if (!store.musicEnabled) sound.stopMusic()
    }

    fun toggleFullscreen() {
        val page: dynamic = document
        try {
            if (page.fullscreenElement != null) page.exitFullscreen() else page.documentElement.requestFullscreen()
        } catch (_: Throwable) {
            // Fullscreen is a comfort; an embed that forbids it changes nothing else.
        }
    }

    fun now(): Long = window.performance.now().toLong()

    /** Start and end of the local day containing the present moment, in epoch milliseconds. */
    fun today(): Pair<Long, Long> {
        val start: dynamic = js("new Date()")
        start.setHours(0, 0, 0, 0)
        val from = (start.getTime() as Double).toLong()
        start.setDate(start.getDate() + 1)
        return from to (start.getTime() as Double).toLong()
    }

    fun epochNow(): Long = (js("Date.now()") as Double).toLong()

    private fun show(next: Screen) {
        screen?.dispose()
        root.clear()
        screen = next
        root.appendChild(next.element)
    }

    private fun keyDown(event: Event) {
        event as KeyboardEvent
        if (event.ctrlKey || event.metaKey || event.altKey) return
        if (!spectatorMode) sound.unlock()
        val current = screen ?: return
        current.onActivity()
        if (current.onKey(event)) event.preventDefault()
    }
}
