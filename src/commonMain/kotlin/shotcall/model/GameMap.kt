package shotcall.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RoundRules(val roundSeconds: Int, val armSeconds: Int, val disarmSeconds: Int, val fuseSeconds: Int)

/** What a zone is furnished with. It only changes how the floor plan is drawn, never the rules. */
@Serializable
enum class Fitting {
    @SerialName("plain") PLAIN,
    @SerialName("dock") DOCK,
    @SerialName("crane") CRANE,
    @SerialName("grating") GRATING,
    @SerialName("tunnel") TUNNEL,
    @SerialName("furnace") FURNACE,
    @SerialName("coolant") COOLANT,
    @SerialName("consoles") CONSOLES,
    @SerialName("desks") DESKS,
}

/** A zone of the map. [x] and [y] are the centre, in percent of the map frame. */
@Serializable
data class Zone(
    val id: String,
    val name: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val fitting: Fitting = Fitting.PLAIN,
)

@Serializable
data class Path(val from: String, val to: String, val seconds: Int)

@Serializable
data class GameMap(
    val id: String,
    val name: String,
    val rules: RoundRules,
    /** Zones where the relay can be armed. */
    val pads: List<String>,
    val zones: List<Zone>,
    val paths: List<Path>,
) {
    private val byId: Map<String, Zone> by lazy { zones.associateBy { it.id } }

    fun zone(id: String): Zone? = byId[id]

    /** Shortest walking time between two zones, or null when either is unknown or they are not connected. */
    fun travelSeconds(from: String, to: String): Int? = route(from, to)?.seconds

    /** The shortest way between two zones, both ends included, or null when there is none. */
    fun route(from: String, to: String): Route? {
        if (from !in byId || to !in byId) return null
        if (from == to) return Route(listOf(from), 0)
        val best = mutableMapOf(from to 0)
        val cameFrom = mutableMapOf<String, String>()
        val open = mutableSetOf(from)
        while (open.isNotEmpty()) {
            val current = open.minBy { best.getValue(it) }
            if (current == to) {
                val zones = generateSequence(to) { cameFrom[it] }.toList().reversed()
                return Route(zones, best.getValue(to))
            }
            open.remove(current)
            for (path in paths) {
                val next = when (current) {
                    path.from -> path.to
                    path.to -> path.from
                    else -> continue
                }
                val cost = best.getValue(current) + path.seconds
                if (cost < (best[next] ?: Int.MAX_VALUE)) {
                    best[next] = cost
                    cameFrom[next] = current
                    open.add(next)
                }
            }
        }
        return null
    }

    /** The way a [move] takes: the shortest one, or the shortest one through its `via` zone. */
    fun route(move: Move): Route? {
        val via = move.via ?: return route(move.from, move.to)
        val first = route(move.from, via) ?: return null
        val second = route(via, move.to) ?: return null
        return Route(first.zones + second.zones.drop(1), first.seconds + second.seconds)
    }
}

/** Zones walked through, in order, and the seconds the walk takes. */
data class Route(val zones: List<String>, val seconds: Int)
