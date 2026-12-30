package shotcall.model

/** Text counterpart of the decision map, using only the facts drawn before a call. */
internal fun GameMap.tacticalMapText(scenario: Scenario): String {
    fun names(markers: List<Marker>): String = if (markers.isEmpty()) "none" else
        markers.groupBy { it.zone }.entries.joinToString(", ") { (id, players) ->
            val low = players.count { it.low }
            "${zone(id)?.name ?: id}: ${players.size}" + if (low > 0) " ($low low health)" else ""
        }

    val relay = scenario.relay
    val relayState = when (relay.state) {
        RelayState.CARRIED -> "carried"
        RelayState.DROPPED -> "dropped"
        RelayState.ARMED -> "armed"
    }
    val relayZone = relay.zone?.let { zone(it)?.name ?: it } ?: "location not shown"
    val relayLocation = if (scenario.relayLastSeen) "last seen at $relayZone" else relayZone
    return "Relay: $relayState, $relayLocation. " +
        "Your team: ${names(scenario.us)}. " +
        "Opponents seen: ${names(scenario.them.filter { it.seen })}. " +
        "Opponents last seen: ${names(scenario.them.filterNot { it.seen })}. " +
        if (scenario.opponentsUnlocated > 0)
            "Opponents not seen now: ${scenario.opponentsUnlocated} (${scenario.opponentsWithoutMarker} with no marker)."
        else ""
}

/** Undirected corridor labels from the same edges the canvas draws, not suggested routes. */
internal fun GameMap.corridorMapText(): String = paths.joinToString("; ", prefix = "Corridor times: ", postfix = ".") { path ->
    "${zone(path.from)?.name ?: path.from} to ${zone(path.to)?.name ?: path.to}: ${path.seconds} seconds"
}
