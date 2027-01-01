package shotcall.net

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import shotcall.content.Library
import shotcall.game.Deck
import shotcall.game.Phase
import shotcall.game.Rules
import shotcall.game.Session

class PhoneDuelTest {
    private val rules = Rules()

    private fun summary(s: Session) = Triple(
        s.scores.map { Triple(it.score, it.correct, it.bestStreak) },
        s.review.map { r -> r.number to r.players.map { it?.call?.slot to it?.points } },
        when (val p = s.phase) {
            is Phase.Deciding -> "deciding ${p.number} ${p.calls.keys.sorted()}"
            is Phase.Reveal -> "reveal ${p.number}"
            Phase.Finished -> "finished"
        },
    )

    /** Plays a whole duel with presses from both phones at random times and a wire that delivers late. */
    private fun playDuel(seed: Int) {
        val random = Random(seed)
        val wire = ArrayDeque<String>()
        val start = 5_000L + random.nextLong(10_000)
        val deckSeed = random.nextLong()
        lateinit var host: DuelHost
        host = DuelHost(Session(rules, Deck(Library.scenarios, deckSeed), 2, start)) { wire.addLast(DuelMessage.encode(it)) }
        val mirror = DuelMirror(rules, Library.scenarios)
        assertTrue(mirror.receive(DuelMessage.decode(DuelMessage.encode(DuelMessage.Begin(deckSeed)))!!))
        var now = start
        val guestPresses = ArrayDeque<Pair<Long, Int>>()
        while (!host.session.finished) {
            now += random.nextLong(1, 40)
            // Presses from the host's own player, and from the guest, which reach the host later.
            if (random.nextInt(60) == 0) host.call(0, random.nextInt(3), now)
            if (random.nextInt(60) == 0) guestPresses.addLast(now + random.nextLong(10, 300) to random.nextInt(3))
            while (guestPresses.isNotEmpty() && guestPresses.first().first <= now) host.call(1, guestPresses.removeFirst().second, now)
            host.advance(now)
            // The guest reads whatever arrived, in order, at a random pace.
            repeat(random.nextInt(0, 4)) { wire.removeFirstOrNull()?.let { assertTrue(mirror.receive(DuelMessage.decode(it)!!), "rejected $it") } }
        }
        while (wire.isNotEmpty()) assertTrue(mirror.receive(DuelMessage.decode(wire.removeFirst())!!))
        val copy = mirror.session!!
        assertTrue(copy.finished)
        assertEquals(summary(host.session), summary(copy), "seed $seed")
        assertTrue(host.session.review.size >= 5, "a real duel was played")
    }

    @Test
    fun theGuestReplaysExactlyTheHostsDuel() {
        repeat(40) { playDuel(it) }
    }

    @Test
    fun aGuestPressStillTooLateForTheRoundDoesNotCount() {
        val messages = mutableListOf<DuelMessage>()
        val host = DuelHost(Session(rules, Deck(Library.scenarios, 3), 2, 0)) { messages += it }
        host.advance(rules.decisionMs + 1)
        assertFalse(host.call(1, 0, rules.decisionMs + 1))
        assertTrue(messages.none { it is DuelMessage.Call })
    }

    @Test
    fun wireMessagesRoundTripAndRejectNonsense() {
        listOf(DuelMessage.Begin(-42), DuelMessage.Tick(0), DuelMessage.Call(1, 2, 61_000), DuelMessage.Press(0), DuelMessage.Quit, DuelMessage.Rematch)
            .forEach { assertEquals(it, DuelMessage.decode(DuelMessage.encode(it))) }
        listOf("", "x", "c|2|0|5", "c|0|3|5", "p|9", "t|-1", "b|", "t|" + "9".repeat(80)).forEach { assertNull(DuelMessage.decode(it), it) }
    }

    @Test
    fun theMirrorRefusesMessagesOutOfOrder() {
        val mirror = DuelMirror(rules, Library.scenarios)
        assertFalse(mirror.receive(DuelMessage.Tick(5)))
        assertTrue(mirror.receive(DuelMessage.Begin(1)))
        assertFalse(mirror.receive(DuelMessage.Begin(1)))
        assertTrue(mirror.receive(DuelMessage.Tick(500)))
        assertFalse(mirror.receive(DuelMessage.Tick(499)))
    }
}
