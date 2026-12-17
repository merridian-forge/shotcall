package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.random.Random

// Live telemetry is ephemeral and stays on the same origin. No storage or network fallback.
private fun liveChannel(): dynamic = try {
    js("new BroadcastChannel('shotcall-live-arena-v1')")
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

    fun sample(players: Int, phase: String, round: Int, seconds: Int, ready: Int) {
        if (closed || channel == null) return
        val packet = "$id|$players|$phase|$round|$seconds|$ready"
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
    private data class Run(val label: String, val received: Double)
    private val channel = liveChannel()
    private val active = linkedMapOf<String, Run>()
    private val idPattern = Regex("[a-f0-9]{1,16}")
    private val frame = if (channel != null) window.setInterval({ update() }, 500) else null

    init {
        if (channel != null) {
            channel.onmessage = { event: dynamic ->
                val data = event.data as? String
                if (data != null && data.length <= 48) receive(data)
            }
        }
        update()
    }

    private fun receive(data: String) {
        val fields = data.split('|')
        val id = fields[0]
        if (!idPattern.matches(id)) return
        if (fields.size == 2 && fields[1] == "stop") {
            active.remove(id)
            update()
            return
        }
        if (fields.size != 6) return
        val players = fields[1].toIntOrNull() ?: return
        val round = fields[3].toIntOrNull() ?: return
        val seconds = fields[4].toIntOrNull() ?: return
        val ready = fields[5].toIntOrNull() ?: return
        if (players !in 1..2 || round !in 0..200 || seconds !in 0..120 || ready !in 0..players) return
        val summary = when (fields[2]) {
            "start" -> "Starting in ${seconds}s"
            "call" -> "Round $round · Choosing · $seconds s left in match · $ready/$players ready"
            "reveal" -> "Round $round · Round complete · $seconds s left in match"
            "final" -> if (players == 2) "Time is up · Duel result pending" else "Time is up · Run complete"
            else -> return
        }
        if (id !in active && active.size >= 8) active.remove(active.keys.first())
        active[id] = Run("${if (players == 1) "Solo" else "Duel"} · $summary", liveNow())
        update()
    }

    private fun update() {
        val now = liveNow()
        active.entries.removeAll { now - it.value.received >= 2500 }
        val text = active.values.lastOrNull()?.label
            ?: if (channel == null) "Live view unavailable in this browser." else "Ready for a solo or duel match in stand mode."
        if (body.textContent != text) body.textContent = text
    }

    fun close() {
        frame?.let(window::clearInterval)
        try { channel?.close() } catch (_: Throwable) {}
        active.clear()
    }
}
