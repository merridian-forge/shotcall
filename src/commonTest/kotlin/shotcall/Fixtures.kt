package shotcall

import shotcall.model.GameMap
import shotcall.model.Marker
import shotcall.model.Path
import shotcall.model.Relay
import shotcall.model.RelayState
import shotcall.model.RoundRules
import shotcall.model.Scenario
import shotcall.model.Side
import shotcall.model.Tag
import shotcall.model.Zone

fun scenario(id: String, best: Int = 0, difficulty: Int = 1): Scenario = Scenario(
    id = id,
    side = Side.ATTACK,
    clock = 30,
    relay = Relay(RelayState.CARRIED, "lane"),
    us = listOf(Marker("lane")),
    them = listOf(Marker("pad")),
    prompt = "One defender on the pad.",
    calls = listOf("Go now", "Wait", "Leave"),
    best = best,
    why = "There is time and only one defender.",
    tags = listOf(Tag.TIME),
    difficulty = difficulty,
)

val smallMap = GameMap(
    id = "yard",
    name = "Yard",
    rules = RoundRules(roundSeconds = 100, armSeconds = 4, disarmSeconds = 7, fuseSeconds = 40),
    pads = listOf("pad"),
    zones = listOf(
        Zone("lane", "Lane", 20.0, 50.0, 10.0, 10.0),
        Zone("pad", "Pad", 50.0, 50.0, 10.0, 10.0),
        Zone("back", "Back", 80.0, 50.0, 10.0, 10.0),
        Zone("roof", "Roof", 50.0, 10.0, 10.0, 10.0),
    ),
    paths = listOf(Path("lane", "pad", 5), Path("pad", "back", 3), Path("lane", "back", 11)),
)
