package shotcall.content

import shotcall.model.GameMap
import shotcall.model.RelayState
import shotcall.model.Scenario
import shotcall.model.ScenarioPack
import shotcall.model.Side

/**
 * Checks that a pack can be played on a map. The JSON schema covers the shape of the file;
 * this covers what a schema cannot: zones that exist, a relay that somebody can be holding,
 * clocks that fit the round rules.
 */
object PackValidator {
    private const val TEAM_SIZE = 5
    private val ID = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

    fun validate(pack: ScenarioPack, map: GameMap): List<String> {
        val problems = mutableListOf<String>()
        if (pack.pack.isBlank()) problems += "the pack has no name"
        if (pack.map != map.id) problems += "the pack is written for map \"${pack.map}\", not \"${map.id}\""
        if (pack.scenarios.isEmpty()) problems += "the pack has no scenario"
        pack.scenarios.groupBy { it.id }.filterValues { it.size > 1 }.keys.forEach { problems += "scenario id \"$it\" is used more than once" }
        pack.scenarios.forEach { scenario -> validate(scenario, map).forEach { problems += "${scenario.id}: $it" } }
        return problems
    }

    fun validate(s: Scenario, map: GameMap): List<String> {
        val problems = mutableListOf<String>()
        fun check(ok: Boolean, message: () -> String) {
            if (!ok) problems += message()
        }

        check(ID.matches(s.id)) { "the id must be lower-case words joined by dashes" }
        check(s.us.size in 1..TEAM_SIZE) { "our side needs 1 to $TEAM_SIZE players, found ${s.us.size}" }
        check(s.them.size <= TEAM_SIZE) { "at most $TEAM_SIZE opponents can be drawn, found ${s.them.size}" }
        check(s.opponentsAlive in s.them.size..TEAM_SIZE) { "themAlive (${s.opponentsAlive}) must be between the opponents drawn (${s.them.size}) and $TEAM_SIZE" }
        (s.us + s.them).map { it.zone }.distinct().filter { map.zone(it) == null }.forEach { problems += "unknown zone \"$it\"" }
        check(s.us.all { it.seen }) { "our own players are always seen" }

        check(s.calls.size == CALLS) { "exactly $CALLS calls are needed, found ${s.calls.size}" }
        check(s.best in s.calls.indices) { "best (${s.best}) does not point at a call" }
        check(s.calls.map { it.trim().lowercase() }.distinct().size == s.calls.size) { "two calls read the same" }
        check(s.calls.all { it.trim().length in 3..MAX_CALL }) { "a call must be 3 to $MAX_CALL characters long" }
        check(s.prompt.trim().length in 8..MAX_PROMPT) { "the prompt must be 8 to $MAX_PROMPT characters long" }
        check(s.why.trim().length in 12..MAX_WHY) { "the reason must be 12 to $MAX_WHY characters long" }
        check(s.tags.isNotEmpty() && s.tags.distinct().size == s.tags.size) { "tags must be present and not repeated" }
        check(s.tools.distinct().size == s.tools.size) { "a tool is listed twice" }
        check(s.difficulty in 1..3) { "difficulty must be 1, 2 or 3" }

        check(s.play.size <= TEAM_SIZE) { "at most $TEAM_SIZE moves can be played, found ${s.play.size}" }
        check(s.play.distinct().size == s.play.size) { "a move is listed twice" }
        s.play.forEach { move ->
            val name = "${move.from} to ${move.to}"
            check(s.us.any { it.zone == move.from }) { "the move $name starts where none of our players is" }
            check(move.via != move.from && move.via != move.to) { "the move $name goes through one of its own ends" }
            check(!move.holds || move.via == null) { "holding ${move.from} cannot go through another zone" }
            if (listOfNotNull(move.from, move.to, move.via).all { map.zone(it) != null }) {
                check(map.route(move) != null) { "there is no way from ${move.from} to ${move.to}" }
            } else {
                problems += "the move $name names an unknown zone"
            }
        }

        val limit = if (s.relay.state == RelayState.ARMED) map.rules.fuseSeconds else map.rules.roundSeconds
        check(s.clock in 1..limit) { "the clock (${s.clock} s) must be between 1 and $limit s for a relay that is ${s.relay.state.name.lowercase()}" }

        val relayZone = s.relay.zone
        if (relayZone == null) {
            problems += "the relay needs a zone"
        } else if (map.zone(relayZone) == null) {
            problems += "unknown relay zone \"$relayZone\""
        } else {
            when (s.relay.state) {
                RelayState.ARMED -> check(relayZone in map.pads) { "a relay can only be armed on a pad, not in \"$relayZone\"" }
                RelayState.CARRIED -> {
                    val attackers = if (s.side == Side.ATTACK) s.us else s.them
                    check(attackers.any { it.zone == relayZone }) { "the relay is carried in \"$relayZone\" but no attacker is drawn there" }
                }
                RelayState.DROPPED -> Unit
            }
        }
        return problems
    }

    private const val CALLS = 3
    private const val MAX_CALL = 34
    private const val MAX_PROMPT = 90
    private const val MAX_WHY = 140
}
