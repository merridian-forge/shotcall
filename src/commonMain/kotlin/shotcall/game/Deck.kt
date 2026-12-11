package shotcall.game

import kotlin.random.Random
import shotcall.model.Scenario

/** A scenario as it is put on screen: the calls are shuffled so the right one has no fixed place. */
data class Presentation(val scenario: Scenario, val order: List<Int>) {
    init {
        require(order.sorted() == scenario.calls.indices.toList()) { "order must be a permutation of the calls" }
    }

    val calls: List<String> get() = order.map { scenario.calls[it] }
    val bestSlot: Int get() = order.indexOf(scenario.best)
}

/**
 * An endless, repeatable sequence of situations for one seed.
 * Every scenario is shown once before any comes back, the same one never appears twice in a row,
 * and the very first situations are easy ones so a new player can settle in.
 */
class Deck(scenarios: List<Scenario>, private val seed: Long) {
    private val scenarios = scenarios.toList()
    private val cycles = mutableListOf<List<Presentation>>()

    init {
        require(this.scenarios.isNotEmpty()) { "a deck needs at least one scenario" }
    }

    val size: Int get() = scenarios.size

    fun at(index: Int): Presentation {
        require(index >= 0) { "index must not be negative" }
        val cycle = index / size
        while (cycles.size <= cycle) cycles += deal(cycles.size)
        return cycles[cycle][index % size]
    }

    private fun deal(cycle: Int): List<Presentation> {
        val random = Random(seed * 31 + cycle)
        val order = scenarios.shuffled(random).toMutableList()
        if (cycle == 0) {
            val warmUp = order.filter { it.difficulty == 1 }.take(WARM_UP)
            order.removeAll(warmUp)
            order.addAll(0, warmUp)
        } else {
            val previous = cycles[cycle - 1].last().scenario
            if (order.size > 1 && order.first().id == previous.id) order.add(order.removeAt(0))
        }
        return order.map { Presentation(it, it.calls.indices.shuffled(random)) }
    }

    private companion object {
        const val WARM_UP = 3
    }
}
