package shotcall.game

/** Ephemeral display state. Only committed totals are sent, never a choice or the best call. */
internal data class LiveArenaSample(
    val id: String,
    val players: Int,
    val phase: String,
    val round: Int,
    val seconds: Int,
    val ready: Int,
    val firstScore: Int,
    val secondScore: Int,
) {
    fun encode(): String = "$id|$players|$phase|$round|$seconds|$ready|$firstScore|$secondScore"
}

internal sealed interface ArenaPacket {
    data class Sample(val state: LiveArenaSample) : ArenaPacket
    data class Stop(val id: String) : ArenaPacket
}

private val arenaId = Regex("[a-f0-9]{1,16}")

/** Same-origin messages are still untrusted: reject malformed, impossible or oversized packets. */
internal fun parseArenaPacket(data: String): ArenaPacket? {
    if (data.length > 64) return null
    val fields = data.split('|')
    val id = fields[0]
    if (!arenaId.matches(id)) return null
    if (fields.size == 2 && fields[1] == "stop") return ArenaPacket.Stop(id)
    if (fields.size != 8) return null
    val players = fields[1].toIntOrNull() ?: return null
    val round = fields[3].toIntOrNull() ?: return null
    val seconds = fields[4].toIntOrNull() ?: return null
    val ready = fields[5].toIntOrNull() ?: return null
    val first = fields[6].toIntOrNull() ?: return null
    val second = fields[7].toIntOrNull() ?: return null
    if (players !in 1..2 || first !in 0..99_999 || second !in 0..99_999 ||
        (players == 1 && second != 0)) return null
    val phase = fields[2]
    val valid = when (phase) {
        "start", "paused-start" -> round == 0 && seconds in 1..3 && ready == 0 && first == 0 && second == 0
        "call", "paused-call" -> round in 1..200 && seconds in 1..75 && ready in 0 until players
        "reveal", "paused-reveal" -> round in 1..200 && seconds in 1..75 && ready == 0
        "final" -> round == 0 && seconds == 0 && ready == 0
        else -> false
    }
    if (!valid) return null
    return ArenaPacket.Sample(LiveArenaSample(id, players, phase, round, seconds, ready, first, second))
}

/** Keep an active stand stable against interleaved heartbeats; expire abandoned tabs. */
internal class LiveArenaTracker {
    private data class Run(val state: LiveArenaSample, val received: Double)
    private val active = linkedMapOf<String, Run>()
    private var selected: String? = null

    fun receive(packet: ArenaPacket, now: Double) {
        current(now)
        when (packet) {
            is ArenaPacket.Stop -> active.remove(packet.id)
            is ArenaPacket.Sample -> {
                val state = packet.state
                val old = active[state.id]?.state
                if (old != null && (old.players != state.players ||
                    state.firstScore < old.firstScore || state.secondScore < old.secondScore ||
                    (old.phase == "final" && state.phase != "final") ||
                    (old.phase.startsWith("paused-") && state.phase.startsWith("paused-") && old != state))) return
                if (state.id !in active && active.size >= 8) {
                    active.entries.filter { it.key != selected }
                        .minByOrNull { it.value.received }?.let { active.remove(it.key) }
                }
                active[state.id] = Run(state, now)
            }
        }
        current(now)
    }

    fun current(now: Double): LiveArenaSample? {
        active.entries.removeAll { now - it.value.received >= 2500 }
        if (selected !in active) selected = active.maxByOrNull { it.value.received }?.key
        return active[selected]?.state
    }
}
