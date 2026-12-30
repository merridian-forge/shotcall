package shotcall.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Side {
    @SerialName("attack") ATTACK,
    @SerialName("defense") DEFENSE,
}

@Serializable
enum class RelayState {
    @SerialName("carried") CARRIED,
    @SerialName("dropped") DROPPED,
    @SerialName("armed") ARMED,
}

@Serializable
enum class Economy {
    @SerialName("full") FULL,
    @SerialName("half") HALF,
    @SerialName("eco") ECO,
}

@Serializable
enum class Tool {
    @SerialName("smoke") SMOKE,
    @SerialName("flash") FLASH,
    @SerialName("scan") SCAN,
}

@Serializable
enum class Tag {
    @SerialName("time") TIME,
    @SerialName("numbers") NUMBERS,
    @SerialName("economy") ECONOMY,
    @SerialName("information") INFORMATION,
    @SerialName("retake") RETAKE,
    @SerialName("post-plant") POST_PLANT,
    @SerialName("rotate") ROTATE,
    @SerialName("clutch") CLUTCH,
    @SerialName("trade") TRADE,
}

@Serializable
data class Relay(val state: RelayState, val zone: String? = null)

/** One player drawn on the map. For opponents, [seen] is false when the position is only a last known one. */
@Serializable
data class Marker(val zone: String, val seen: Boolean = true, val low: Boolean = false)

/**
 * What one of our groups does once the right call is made: walk from [from] to [to], through [via]
 * when the shortest way is not the one meant. A move whose two ends are the same zone means "hold here".
 */
@Serializable
data class Move(val from: String, val to: String, val via: String? = null) {
    val holds: Boolean get() = from == to
}

@Serializable
data class Scenario(
    val id: String,
    val side: Side,
    /** Seconds left on the round clock, or on the fuse once the relay is armed. */
    val clock: Int,
    val relay: Relay,
    val us: List<Marker>,
    val them: List<Marker>,
    /** Opponents alive, when some of them are not located on the map. */
    val themAlive: Int? = null,
    val economy: Economy = Economy.FULL,
    val tools: List<Tool> = emptyList(),
    val prompt: String,
    val calls: List<String>,
    val best: Int,
    /** The right call, played out on the map while the reason is shown. Empty when there is nothing to show. */
    val play: List<Move> = emptyList(),
    val why: String,
    val tags: List<Tag>,
    val difficulty: Int,
) {
    val opponentsAlive: Int get() = themAlive ?: them.size
    /** Alive opponents not currently seen, including those with only a last-known marker. */
    val opponentsUnlocated: Int get() = (opponentsAlive - them.count { it.seen }).coerceAtLeast(0)
    val opponentsWithoutMarker: Int get() = (opponentsAlive - them.size).coerceAtLeast(0)

    /** The defense knows a carried relay's location only as a last sighting when all its carrier-zone markers are stale. */
    val relayLastSeen: Boolean get() = side == Side.DEFENSE && relay.state == RelayState.CARRIED &&
        them.any { it.zone == relay.zone } && them.none { it.zone == relay.zone && it.seen }
}

@Serializable
data class ScenarioPack(val pack: String, val map: String, val scenarios: List<Scenario>)
