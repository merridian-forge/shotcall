package shotcall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import shotcall.content.ContentError
import shotcall.content.Library
import shotcall.content.PackValidator
import shotcall.content.Packs
import shotcall.model.Marker
import shotcall.model.Move
import shotcall.model.Relay
import shotcall.model.RelayState
import shotcall.model.ScenarioPack
import shotcall.model.Side

class ContentTest {
    private fun problems(change: (shotcall.model.Scenario) -> shotcall.model.Scenario) =
        PackValidator.validate(change(scenario("base")), smallMap)

    @Test
    fun shippedContentIsValid() {
        assertTrue(Library.scenarios.size >= 40)
        assertEquals(Library.scenarios.size, Library.scenarios.map { it.id }.toSet().size)
    }

    @Test
    fun shippedContentSpreadsTheRightCallAndTheSides() {
        val all = Library.scenarios
        assertEquals(setOf(0, 1, 2), all.map { it.best }.toSet())
        assertTrue(all.count { it.side == Side.ATTACK } >= all.size / 3)
        assertTrue(all.count { it.side == Side.DEFENSE } >= all.size / 3)
        assertTrue(all.count { it.difficulty == 1 } >= 3, "the warm-up needs three easy situations")
    }

    @Test
    fun shippedMapIsConnectedAndItsPadsExist() {
        val map = Library.map
        assertTrue(map.pads.isNotEmpty() && map.pads.all { map.zone(it) != null })
        assertTrue(map.paths.all { map.zone(it.from) != null && map.zone(it.to) != null && it.seconds > 0 })
        val first = map.zones.first().id
        assertTrue(map.zones.all { map.travelSeconds(first, it.id) != null })
    }

    @Test
    fun travelTimeTakesTheShortestWay() {
        assertEquals(0, smallMap.travelSeconds("lane", "lane"))
        assertEquals(8, smallMap.travelSeconds("lane", "back"))
        assertEquals(8, smallMap.travelSeconds("back", "lane"))
        assertNull(smallMap.travelSeconds("lane", "roof"))
        assertNull(smallMap.travelSeconds("lane", "nowhere"))
    }

    @Test
    fun timesQuotedInTheShippedReasonsMatchTheMap() {
        val map = Library.map
        assertEquals(18, map.travelSeconds("north-lane", "south-pad"))
        assertEquals(7, map.travelSeconds("mid", "south-pad"))
        assertEquals(3, map.travelSeconds("north-back", "north-pad"))
        assertEquals(8, map.travelSeconds("link", "north-pad"))
        assertEquals(13, map.travelSeconds("north-pad", "south-pad"))
        assertEquals(16, listOf("north-pad" to "north-back", "north-back" to "link", "link" to "south-back", "south-back" to "south-pad").sumOf { (a, b) -> map.travelSeconds(a, b)!! })
        assertEquals(23, map.travelSeconds("south-lane", "north-lane")!! + map.travelSeconds("north-lane", "north-pad")!!)
        assertEquals(6, map.travelSeconds("def-spawn", "south-back"))
        assertEquals(18, map.travelSeconds("att-spawn", "north-lane")!! + map.travelSeconds("north-lane", "north-pad")!! + map.rules.armSeconds)
    }

    @Test
    fun timesQuotedInTheCore04ReasonsMatchTheMap() {
        val map = Library.map
        val rules = map.rules
        // one-second-short: one second too slow, so saving is right.
        assertEquals(15, map.travelSeconds("link", "south-pad")!! + rules.disarmSeconds)
        // hurt-last-one: 5 s to spare on a 20 s fuse.
        assertEquals(15, map.travelSeconds("link", "north-pad")!! + rules.disarmSeconds)
        // retake-as-three: the last one to the Coolant room, then the pad and the disarm.
        assertEquals(13, map.travelSeconds("north-pad", "south-back"))
        assertEquals(23, 13 + map.travelSeconds("south-back", "south-pad")!! + rules.disarmSeconds)
        // split-their-stack: South is armed before the North three can follow.
        assertEquals(7, map.travelSeconds("mid", "south-pad"))
        assertTrue(map.travelSeconds("mid", "south-pad")!! + rules.armSeconds < map.travelSeconds("north-pad", "south-pad")!!)
        // step-up-to-trade
        assertEquals(3, map.travelSeconds("north-back", "north-pad"))
        // closest-takes-the-relay: 18 s from the Loading dock, 21 s from the Catwalk.
        assertEquals(18, map.travelSeconds("att-spawn", "mid")!! + map.travelSeconds("mid", "north-pad")!! + rules.armSeconds)
        assertEquals(21, map.travelSeconds("north-lane", "mid")!! + map.travelSeconds("mid", "north-pad")!! + rules.armSeconds)
        // one-second-spare: both pads are 14 s from the Loading dock.
        assertEquals(14, map.travelSeconds("att-spawn", "north-pad"))
        assertEquals(14, map.travelSeconds("att-spawn", "south-pad"))
        // arm-before-they-arrive
        assertEquals(9, map.travelSeconds("north-lane", "north-pad")!! + rules.armSeconds)
        assertEquals(13, map.travelSeconds("south-back", "north-pad"))
        // retake-the-quiet-way
        assertEquals(8, map.route(Move("link", "south-pad", via = "south-back"))!!.seconds)
        assertEquals(14, map.route(Move("link", "south-pad", via = "mid"))!!.seconds)
        // stop-the-disarm: a disarm started now beats a 9 s fuse.
        assertTrue(rules.disarmSeconds < 9)
    }

    @Test
    fun theGameShipsAHardEnd() {
        val hard = Library.scenarios.count { it.difficulty == 3 }
        assertTrue(hard >= 7, "only $hard difficulty-3 situations")
        assertTrue(Library.scenarios.size >= 54)
    }

    @Test
    fun crossfire_call_describes_the_actual_hold_play() {
        val round = Library.scenarios.single { it.id == "crossfire-after-plant" }
        assertEquals("Hold three separate angles", round.calls[round.best])
        assertEquals(3, round.play.size)
        assertTrue(round.play.all { it.holds })
    }

    @Test
    fun validScenarioHasNoProblem() {
        assertEquals(emptyList(), problems { it })
    }

    @Test
    fun validatorNamesEachProblem() {
        assertTrue(problems { it.copy(us = listOf(Marker("moon"))) }.any { "unknown zone \"moon\"" in it })
        assertTrue(problems { it.copy(best = 3) }.any { "best" in it })
        assertTrue(problems { it.copy(calls = listOf("Go", "go ", "Wait")) }.any { "read the same" in it })
        assertTrue(problems { it.copy(calls = listOf("Go now", "Wait")) }.any { "exactly 3 calls" in it })
        assertTrue(problems { it.copy(clock = 0) }.any { "clock" in it })
        assertTrue(problems { it.copy(clock = 101) }.any { "clock" in it })
        assertTrue(problems { it.copy(themAlive = 0) }.any { "themAlive" in it })
        assertTrue(problems { it.copy(themAlive = 6) }.any { "themAlive" in it })
        assertTrue(problems { it.copy(us = emptyList()) }.any { "our side" in it })
        assertTrue(problems { it.copy(us = listOf(Marker("lane", seen = false))) }.any { "always seen" in it })
        assertTrue(problems { it.copy(difficulty = 4) }.any { "difficulty" in it })
        assertTrue(problems { it.copy(id = "Bad Id") }.any { "id" in it })
        assertTrue(problems { it.copy(prompt = "Short") }.any { "prompt" in it })
        assertTrue(problems { it.copy(tags = emptyList()) }.any { "tags" in it })
    }

    @Test
    fun relayMustBeSomewhereThatMakesSense() {
        assertTrue(problems { it.copy(relay = Relay(RelayState.CARRIED)) }.any { "needs a zone" in it })
        assertTrue(problems { it.copy(relay = Relay(RelayState.CARRIED, "back")) }.any { "no attacker" in it })
        assertTrue(problems { it.copy(relay = Relay(RelayState.ARMED, "lane")) }.any { "only be armed on a pad" in it })
        assertTrue(problems { it.copy(relay = Relay(RelayState.ARMED, "pad"), clock = 41) }.any { "clock" in it })
        assertEquals(emptyList(), problems { it.copy(relay = Relay(RelayState.DROPPED, "back")) })
        assertEquals(emptyList(), problems { it.copy(side = Side.DEFENSE, relay = Relay(RelayState.CARRIED, "pad")) })
    }

    @Test
    fun packLevelProblemsAreReported() {
        val pack = ScenarioPack("test", "elsewhere", listOf(scenario("a"), scenario("a")))
        val found = PackValidator.validate(pack, smallMap)
        assertTrue(found.any { "written for map" in it })
        assertTrue(found.any { "more than once" in it })
        assertTrue(PackValidator.validate(ScenarioPack("empty", "yard", emptyList()), smallMap).any { "no scenario" in it })
    }

    @Test
    fun unreadableOrMistypedFilesAreRefusedWithAMessage() {
        assertFailsWith<ContentError> { Packs.parsePack("not json") }
        assertFailsWith<ContentError> { Packs.parsePack("""{"pack":"p","map":"yard","scenarios":[],"extra":1}""") }
        assertFailsWith<ContentError> { Packs.parseMap("""{"id":"x"}""") }
        val error = assertFailsWith<ContentError> { Packs.load("""{"pack":"p","map":"yard","scenarios":[]}""", smallMap) }
        assertTrue("no scenario" in error.message.orEmpty())
    }

    @Test
    fun routesListEveryZoneWalkedThrough() {
        assertEquals(listOf("lane", "pad", "back"), smallMap.route("lane", "back")?.zones)
        assertEquals(listOf("lane"), smallMap.route("lane", "lane")?.zones)
        assertNull(smallMap.route("lane", "roof"))
        val detour = smallMap.route(Move("lane", "pad", via = "back"))
        assertEquals(listOf("lane", "pad", "back", "pad"), detour?.zones)
        assertEquals(11, detour?.seconds)
        assertNull(smallMap.route(Move("lane", "pad", via = "roof")))
    }

    @Test
    fun aPlayMustStartFromOurPlayersAndBeWalkable() {
        assertEquals(emptyList(), problems { it.copy(play = listOf(Move("lane", "pad"))) })
        assertEquals(emptyList(), problems { it.copy(play = listOf(Move("lane", "lane"))) })
        assertEquals(emptyList(), problems { it.copy(play = listOf(Move("lane", "back", via = "pad"))) })
        assertTrue(problems { it.copy(play = listOf(Move("pad", "back"))) }.any { "none of our players" in it })
        assertTrue(problems { it.copy(play = listOf(Move("lane", "roof"))) }.any { "no way" in it })
        assertTrue(problems { it.copy(play = listOf(Move("lane", "attic"))) }.any { "unknown zone" in it })
        assertTrue(problems { it.copy(play = listOf(Move("lane", "pad", via = "pad"))) }.any { "own ends" in it })
        assertTrue(problems { it.copy(play = listOf(Move("lane", "lane", via = "pad"))) }.any { "cannot go through" in it })
        assertTrue(problems { it.copy(play = listOf(Move("lane", "pad"), Move("lane", "pad"))) }.any { "listed twice" in it })
    }

    @Test
    fun everyShippedSituationPlaysItsRightCallOut() {
        val map = Library.map
        Library.scenarios.forEach { scenario ->
            assertTrue(scenario.play.isNotEmpty(), "${scenario.id} shows nothing on the map")
            scenario.play.forEach { move ->
                val route = map.route(move)
                assertTrue(route != null, "${scenario.id}: ${move.from} to ${move.to} cannot be walked")
                // A walk that cannot finish on the clock would teach the opposite of the reason given.
                assertTrue(route.seconds <= scenario.clock, "${scenario.id}: ${route.seconds} s walk with ${scenario.clock} s left")
            }
        }
    }
}
