package shotcall.content

import shotcall.model.GameMap
import shotcall.model.Scenario

/** The map and every situation that ships with the game, checked when first read. */
object Library {
    val map: GameMap by lazy { Packs.parseMap(Bundled.map) }

    val scenarios: List<Scenario> by lazy {
        val all = Bundled.packs.flatMap { Packs.load(it, map).scenarios }
        val repeated = all.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (repeated.isNotEmpty()) throw ContentError("Scenario ids used in more than one pack: ${repeated.joinToString()}")
        all
    }
}
