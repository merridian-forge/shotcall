package shotcall.net

import shotcall.game.Deck
import shotcall.game.Phase
import shotcall.game.Rules
import shotcall.game.Session
import shotcall.model.Scenario

/** What the two phones of a duel say to each other over their data channel. */
sealed interface DuelMessage {
    /** The host started the run: both phones deal the same deck from this seed. */
    data class Begin(val seed: Long) : DuelMessage

    /** The host's session has been advanced to [at] ms after the run started. */
    data class Tick(val at: Long) : DuelMessage

    /** The host accepted a call [at] ms after the run started. */
    data class Call(val player: Int, val slot: Int, val at: Long) : DuelMessage

    /** The guest pressed one of its calls; the host decides whether it counts. */
    data class Press(val slot: Int) : DuelMessage

    data object Quit : DuelMessage

    /** One phone asked for another run on the same connection. */
    data object Rematch : DuelMessage

    companion object {
        fun encode(message: DuelMessage): String = when (message) {
            is Begin -> "b|${message.seed}"
            is Tick -> "t|${message.at}"
            is Call -> "c|${message.player}|${message.slot}|${message.at}"
            is Press -> "p|${message.slot}"
            Quit -> "q"
            Rematch -> "r"
        }

        fun decode(text: String): DuelMessage? {
            if (text.length > 64) return null
            val f = text.split('|')
            return when (f[0]) {
                "b" -> f.getOrNull(1)?.toLongOrNull()?.let(::Begin)
                "t" -> f.getOrNull(1)?.toLongOrNull()?.takeIf { it >= 0 }?.let(::Tick)
                "c" -> {
                    val player = f.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..1 } ?: return null
                    val slot = f.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..2 } ?: return null
                    val at = f.getOrNull(3)?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
                    Call(player, slot, at)
                }
                "p" -> f.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..2 }?.let(::Press)
                "q" -> Quit
                "r" -> Rematch
                else -> null
            }
        }
    }
}

/**
 * The phone that starts the duel owns the only session that decides anything. It plays player 1,
 * applies the guest's presses when they arrive, and tells the guest every accepted call and every
 * moment its session changed phase, so the guest can replay exactly the same run.
 */
class DuelHost(val session: Session, private val send: (DuelMessage) -> Unit) {
    private var sentPhase: Phase? = null
    private var lastTick = Long.MIN_VALUE

    private fun at(now: Long) = (now - session.startedAt).coerceAtLeast(0)

    fun advance(now: Long) {
        session.advance(now)
        if (session.phase !== sentPhase || now - lastTick >= TICK_MS) tick(now)
    }

    fun call(player: Int, slot: Int, now: Long): Boolean {
        val accepted = session.call(player, slot, now)
        if (accepted) {
            send(DuelMessage.Call(player, slot, at(now)))
            sentPhase = session.phase
            lastTick = now
        } else {
            tick(now)
        }
        return accepted
    }

    private fun tick(now: Long) {
        send(DuelMessage.Tick(at(now)))
        sentPhase = session.phase
        lastTick = now
    }

    companion object {
        const val TICK_MS = 200L
    }
}

/**
 * The guest phone's copy of the host's session. It never advances on its own clock: it is moved
 * only by what the host reports, in order, so both screens always agree on every call and score.
 */
class DuelMirror(private val rules: Rules, private val scenarios: List<Scenario>, private val ids: List<String> = emptyList()) {
    var session: Session? = null
        private set

    /** The latest host time reported, in ms after the run started. */
    var hostAt: Long = 0
        private set

    /** Applies one message from the host. Returns false when it cannot belong to this run. */
    fun receive(message: DuelMessage): Boolean {
        when (message) {
            is DuelMessage.Begin -> {
                if (session != null) return false
                session = Session(rules, Deck(scenarios, message.seed), 2, 0, ids)
                hostAt = 0
            }
            is DuelMessage.Tick -> {
                val current = session ?: return false
                if (message.at < hostAt) return false
                hostAt = message.at
                current.advance(message.at)
            }
            is DuelMessage.Call -> {
                val current = session ?: return false
                if (message.at < hostAt) return false
                hostAt = message.at
                return current.call(message.player, message.slot, message.at)
            }
            is DuelMessage.Press, DuelMessage.Quit, DuelMessage.Rematch -> return false
        }
        return true
    }
}
