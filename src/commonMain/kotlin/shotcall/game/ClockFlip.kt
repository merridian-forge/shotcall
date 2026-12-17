package shotcall.game

import shotcall.model.GameMap
import shotcall.model.RelayState
import shotcall.model.Route
import shotcall.model.Scenario
import shotcall.model.Side

/**
 * A post-game counterfactual. Only the clock changes. These hand-authored lessons state
 * what the changed clock makes possible, not who would win a hypothetical fight.
 */
private data class ClockLesson(
    val scenarioId: String,
    val changedSeconds: Int,
    val from: String,
    val situation: String,
    val ifPossible: String,
    val ifImpossible: String,
    val coaching: String,
)

private val lessons = listOf(
    ClockLesson("disarm-right-away", 8, "south-back",
        "All attackers are down. You are in the Coolant room; the relay is armed on South pad.",
        "Go straight to the relay and disarm.", "Leave and keep the loadout.",
        "Make the walk and the disarm fit before committing. A clear pad cannot give you time back."),
    ClockLesson("already-won", 14, "north-back",
        "You are the last attacker. The relay is armed on North pad; two defenders are in the Furnace.",
        "Keep an angle on the relay and be ready to interrupt.", "Break sight and let the fuse win.",
        "Only expose yourself if they actually have time to finish. A possible disarm is not a guaranteed one."),
    ClockLesson("clock-wins-it", 16, "mid",
        "You are defending. Three attackers have the relay in the Crane hall. Your team is covering both pads.",
        "Keep both pads covered and deny the arm.", "Stay out of sight and let the clock expire.",
        "Count the quickest route to either pad. When an arm is possible, deny the objective rather than chasing."),
    ClockLesson("retake-out-of-time", 23, "link",
        "Two defenders are in the Control room. The relay is armed on North pad. The last attacker is in the Furnace.",
        "Move together and contest the relay now.", "Leave and keep both loadouts.",
        "The remaining margin is time to clear the attacker, not proof the retake will succeed."),
)

internal data class ClockFlipLeg(val from: String, val to: String, val seconds: Int)

/** The map route and objective rules are shared with the timed game, not duplicate constants. */
internal data class ClockFlip(
    val scenario: Scenario,
    val changedSeconds: Int,
    val route: Route,
    val routeNames: List<String>,
    val routeLegs: List<ClockFlipLeg>,
    val objective: String,
    val actionSeconds: Int,
    val situation: String,
    val ifPossible: String,
    val ifImpossible: String,
    val coaching: String,
    val roundNumber: Int?,
) {
    val requiredSeconds: Int get() = route.seconds + actionSeconds
    // Completing exactly at zero is deliberately not used in the authored examples.
    val possible: Boolean get() = changedSeconds > requiredSeconds
    val originalPossible: Boolean get() = scenario.clock > requiredSeconds
    val bestCall: String get() = if (possible) ifPossible else ifImpossible
    val originalCall: String get() = if (originalPossible) ifPossible else ifImpossible
    val choices: List<String> get() = if (scenario.side == Side.ATTACK)
        listOf(ifImpossible, ifPossible) else listOf(ifPossible, ifImpossible)
}

internal fun makeClockFlip(map: GameMap, scenario: Scenario, roundNumber: Int? = null): ClockFlip? {
    val lesson = lessons.firstOrNull { it.scenarioId == scenario.id } ?: return null
    val armed = scenario.relay.state == RelayState.ARMED
    val limit = if (armed) map.rules.fuseSeconds else map.rules.roundSeconds
    val route = if (armed) {
        map.route(lesson.from, scenario.relay.zone ?: return null)
    } else {
        map.pads.mapNotNull { map.route(lesson.from, it) }.minByOrNull { it.seconds }
    } ?: return null
    val action = if (armed) map.rules.disarmSeconds else map.rules.armSeconds
    val required = route.seconds + action
    val changed = lesson.changedSeconds
    if (changed !in 1..limit || scenario.clock == required || changed == required ||
        (scenario.clock > required) == (changed > required)) return null
    val routeNames = route.zones.map { map.zone(it)?.name ?: return null }
    val routeLegs = route.zones.zipWithNext().mapIndexed { index, (from, to) ->
        val seconds = map.paths.asSequence().filter { path ->
            (path.from == from && path.to == to) || (path.to == from && path.from == to)
        }.minOfOrNull { it.seconds } ?: return null
        ClockFlipLeg(routeNames[index], routeNames[index + 1], seconds)
    }
    if (routeLegs.sumOf { it.seconds } != route.seconds) return null
    return ClockFlip(
        scenario, changed, route, routeNames, routeLegs,
        if (armed) "disarm" else "arm", action, lesson.situation,
        lesson.ifPossible, lesson.ifImpossible, lesson.coaching, roundNumber,
    )
}

/** The authored untimed practice order starts with the shortest, clearest counterfactual. */
internal fun clockFlipPractice(map: GameMap, scenarios: List<Scenario>): List<ClockFlip> =
    lessons.mapNotNull { lesson ->
        scenarios.firstOrNull { it.id == lesson.scenarioId }?.let { makeClockFlip(map, it) }
    }

/** First teach a missed applicable call, then a played applicable call, then a labeled training round. */
internal fun chooseClockFlip(map: GameMap, scenarios: List<Scenario>, rounds: List<RoundReview>): ClockFlip? {
    val recovered = rounds.mapNotNull { round ->
        if (round.players.none { it?.call != null }) return@mapNotNull null
        makeClockFlip(map, round.presentation.scenario, round.number + 1)?.let { round to it }
    }
    return recovered.firstOrNull { (round, _) -> round.players.any { it?.call != null && !it.correct } }?.second
        ?: recovered.firstOrNull()?.second
        ?: lessons.firstNotNullOfOrNull { lesson ->
            scenarios.firstOrNull { it.id == lesson.scenarioId }?.let { makeClockFlip(map, it) }
        }
}


/** Called only when the duel is complete. Omit unplayed, solo and single-answer situations. */
internal fun duelClockRecap(map: GameMap, rounds: List<RoundReview>): DuelClockRecap? =
    rounds.firstNotNullOfOrNull { round ->
        if (round.players.size != 2 || round.players.any { it?.call == null }) return@firstNotNullOfOrNull null
        makeClockFlip(map, round.presentation.scenario)?.let { DuelClockRecap(it.scenario.id, round.number + 1) }
    }
