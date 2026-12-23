package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import shotcall.game.LiveArenaSample
import shotcall.game.LiveArenaTracker
import shotcall.game.parseArenaPacket
import kotlin.random.Random

// Live telemetry is ephemeral and stays on the same origin. No storage or network fallback.
private fun liveChannel(): dynamic = try {
    js("new BroadcastChannel('shotcall-live-arena-v3')")
} catch (_: Throwable) {
    null
}

private fun liveNow(): Double = window.performance.now()

internal class LiveArenaRun {
    private val channel = liveChannel()
    private val id = Random.nextLong().toULong().toString(16)
    private var last = ""
    private var lastPost = -1000.0
    private var closed = false
    private val pageHide: (Event) -> Unit = { close() }

    init {
        if (channel != null) window.addEventListener("pagehide", pageHide)
    }

    fun sample(players: Int, phase: String, round: Int, seconds: Int, ready: Int, scores: List<Int> = emptyList()) {
        if (closed || channel == null) return
        val packet = LiveArenaSample(id, players, phase, round, seconds, ready,
            scores.getOrElse(0) { 0 }, scores.getOrElse(1) { 0 }).encode()
        val now = liveNow()
        if (packet == last && now - lastPost < 750) return
        last = packet
        lastPost = now
        try { channel.postMessage(packet) } catch (_: Throwable) {}
    }

    fun close() {
        if (closed) return
        closed = true
        if (channel == null) return
        window.removeEventListener("pagehide", pageHide)
        try {
            if (last.isNotEmpty()) channel.postMessage("$id|stop")
            channel.close()
        } catch (_: Throwable) {}
    }
}

internal class LiveArenaBoard(private val body: HTMLElement) {
    private val channel = liveChannel()
    private val tracker = LiveArenaTracker()
    private val status = body.add("p", "live-arena-state")
    private val display = body.add("div", "live-score-display")
    private val seats = display.add("div", "live-score-seats")
    private val first = seats.add("div", "arena-seat arena-seat-1") {
        add("span", "arena-seat-label", "Player 1")
    }
    private val firstScore = first.add("span", "live-player-1 live-total")
    private val second = seats.add("div", "arena-seat arena-seat-2") {
        add("span", "arena-seat-label", "Player 2")
    }
    private val secondScore = second.add("span", "live-player-2 live-total")
    private val clock = display.add("div", "live-arena-clock")
    private val timeLeft = clock.add("span", "live-clock-value")
    private val progress = clock.add("progress", "live-clock-progress") {
        setAttribute("max", "75")
        setAttribute("aria-label", "Time remaining in this match, seconds")
    }
    private val frame = if (channel != null) window.setInterval({ update() }, 500) else null

    init {
        display.add("p", "live-arena-note", "Live totals · not a saved result. Choices stay on the game screen.")
        if (channel != null) channel.onmessage = { event: dynamic ->
            val data = event.data as? String
            if (data != null) {
                parseArenaPacket(data)?.let { tracker.receive(it, liveNow()) }
                update()
            }
        }
        update()
    }

    private fun update() {
        val state = tracker.current(liveNow())
        if (state == null) {
            display.setAttribute("hidden", "")
            body.classList.remove("is-arena-paused")
            status.textContent = if (channel == null) "Live view unavailable in this browser."
                else "Ready for a solo or duel match in stand mode."
            return
        }
        display.removeAttribute("hidden")
        val paused = state.phase.startsWith("paused-")
        body.toggle("is-arena-paused", paused)
        val summary = when (state.phase.removePrefix("paused-")) {
            "start" -> "Starting in ${state.seconds}s"
            "call" -> "Round ${state.round} · Choosing · ${state.ready}/${state.players} ready"
            "reveal" -> "Round ${state.round} · Round complete"
            else -> "Time is up · Result pending"
        }
        val text = "${if (state.players == 1) "Solo" else "Duel"} · ${if (paused) "PAUSED · " else ""}$summary"
        if (status.textContent != text) status.textContent = text
        firstScore.textContent = state.firstScore.grouped()
        secondScore.textContent = state.secondScore.grouped()
        if (state.players == 1) second.setAttribute("hidden", "") else second.removeAttribute("hidden")
        val remaining = if (state.phase.removePrefix("paused-") == "start") 75 else state.seconds
        progress.setAttribute("value", remaining.toString())
        timeLeft.textContent = "${remaining}s left"
    }

    fun close() {
        frame?.let(window::clearInterval)
        try { channel?.close() } catch (_: Throwable) {}
    }
}
