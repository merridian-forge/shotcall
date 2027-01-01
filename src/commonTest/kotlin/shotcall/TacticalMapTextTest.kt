package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import shotcall.model.Marker
import shotcall.model.Move
import shotcall.model.Relay
import shotcall.model.RelayState
import shotcall.model.corridorMapText
import shotcall.model.tacticalMapText

class TacticalMapTextTest {
    @Test
    fun distinguishes_positions_that_are_seen_last_seen_and_unknown() {
        val round = scenario("sample").copy(
            relay = Relay(RelayState.ARMED, "pad"),
            us = listOf(Marker("lane", low = true), Marker("lane")),
            them = listOf(Marker("back"), Marker("pad", seen = false)),
            themAlive = 3,
        )
        assertEquals(
            "Relay: armed, Pad. Your team: Lane: 2 (1 low health). Opponents seen: Back: 1. " +
                "Opponents last seen: Pad: 1. Opponents not seen now: 2 (1 with no marker).",
            smallMap.tacticalMapText(round),
        )
    }

    @Test
    fun all_shipped_last_seen_markers_are_counted_as_not_currently_seen() {
        val scenarios = shotcall.content.Library.scenarios.associateBy { it.id }
        val expected = mapOf(
            "one-is-not-an-attack" to 4,
            "watch-the-drop" to 3,
            "light-loadouts-in-pairs" to 5,
            "peek-the-disarm" to 1,
            "retake-the-quiet-way" to 1,
            "arm-before-they-arrive" to 1,
        )
        assertEquals(expected.keys, scenarios.values.filter { round -> round.them.any { !it.seen } }.map { it.id }.toSet())
        expected.forEach { (id, count) ->
            val round = scenarios.getValue(id)
            assertEquals(count, round.opponentsUnlocated, id)
            assertTrue("Opponents not seen now: $count" in shotcall.content.Library.map.tacticalMapText(round), id)
        }
        val staleRelay = setOf("one-is-not-an-attack", "light-loadouts-in-pairs")
        assertEquals(staleRelay, scenarios.values.filter { it.relayLastSeen }.map { it.id }.toSet())
        staleRelay.forEach { id ->
            assertTrue(shotcall.content.Library.map.tacticalMapText(scenarios.getValue(id)).startsWith("Relay: carried, last seen at Loading dock."))
        }
    }

    @Test
    fun changing_the_solution_does_not_change_map_facts() {
        val round = scenario("sample")
        assertEquals(
            smallMap.tacticalMapText(round),
            smallMap.tacticalMapText(round.copy(best = 2, why = "SECRET", play = listOf(Move("lane", "pad")))),
        )
        assertTrue(smallMap.tacticalMapText(round.copy(relay = Relay(RelayState.DROPPED))).startsWith("Relay: dropped, location not shown."))
    }

    @Test
    fun corridor_text_uses_drawn_edges_not_shortest_path_answers() {
        assertEquals(
            "Corridor times: Lane to Pad: 5 seconds; Pad to Back: 3 seconds; Lane to Back: 11 seconds.",
            smallMap.corridorMapText(),
        )
    }
}
