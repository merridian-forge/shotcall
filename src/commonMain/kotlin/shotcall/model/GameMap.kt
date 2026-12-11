package shotcall.model

import kotlinx.serialization.Serializable

@Serializable
data class RoundRules(val roundSeconds: Int, val armSeconds: Int, val disarmSeconds: Int, val fuseSeconds: Int)

/** A zone of the map. [x] and [y] are the centre, in percent of the map frame. */
@Serializable
data class Zone(val id: String, val name: String, val x: Double, val y: Double, val w: Double, val h: Double)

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
    fun travelSeconds(from: String, to: String): Int? {
        if (from !in byId || to !in byId) return null
        if (from == to) return 0
        val best = mutableMapOf(from to 0)
        val open = mutableSetOf(from)
        while (open.isNotEmpty()) {
            val current = open.minBy { best.getValue(it) }
            if (current == to) return best.getValue(current)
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
                    open.add(next)
                }
            }
        }
        return null
    }
}
