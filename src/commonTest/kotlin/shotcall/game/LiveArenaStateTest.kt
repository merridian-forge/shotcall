package shotcall.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class LiveArenaStateTest {
    private fun sample(id: String = "a", first: Int = 0, second: Int = 0, round: Int = 1,
                       phase: String = "call", seconds: Int = 74, ready: Int = 0) =
        LiveArenaSample(id, 2, phase, round, seconds, ready, first, second)

    @Test fun packetRoundTripHasNoChoiceOrScenario() {
        val sample = sample(first = 120, second = 100, ready = 1)
        assertEquals("a|2|call|1|74|1|120|100", sample.encode())
        assertEquals(sample, assertIs<ArenaPacket.Sample>(parseArenaPacket(sample.encode())).state)
        assertEquals(ArenaPacket.Stop("a"), parseArenaPacket("a|stop"))
    }

    @Test fun rejectsInvalidMessagesAndStates() {
        listOf("", "not-a-player|stop", "a|2|call|1|75|0", "a|2|call|1|75|2|0|0",
            "a|1|call|1|75|0|0|50", "a|2|reveal|1|75|1|0|0",
            "a|2|call|1|76|0|0|0", "a|2|call|1|74|0|-1|0",
            "a|2|call|1|74|0|100000|0", "a|2|start|1|3|0|0|0",
            "a|2|final|0|1|0|0|0", "a|2|bestCall|1|4|0|0|0",
            "a".repeat(65)).forEach { assertNull(parseArenaPacket(it), it) }
    }

    @Test fun firstStandRemainsSelectedAcrossInterleavedHeartbeats() {
        val tracker = LiveArenaTracker()
        tracker.receive(ArenaPacket.Sample(sample("a", 100, 50)), 0.0)
        tracker.receive(ArenaPacket.Sample(sample("b", 200, 150)), 100.0)
        tracker.receive(ArenaPacket.Sample(sample("a", 200, 150)), 200.0)
        tracker.receive(ArenaPacket.Sample(sample("b", 300, 200)), 300.0)
        assertEquals("a", tracker.current(300.0)?.id)
        assertEquals(200, tracker.current(300.0)?.firstScore)
        tracker.receive(ArenaPacket.Stop("a"), 350.0)
        assertEquals("b", tracker.current(350.0)?.id)
    }

    @Test fun expiredStandClearsWithoutPersistingResult() {
        val tracker = LiveArenaTracker()
        tracker.receive(ArenaPacket.Sample(sample(first = 150, second = 100)), 100.0)
        assertEquals(150, tracker.current(2599.0)?.firstScore)
        assertNull(tracker.current(2600.0))
        tracker.receive(ArenaPacket.Sample(sample("b", 300, 200)), 2601.0)
        tracker.receive(ArenaPacket.Stop("b"), 2602.0)
        assertNull(tracker.current(2602.0))
    }

    @Test fun totalsCannotRewindAndFinalCannotBecomeActiveAgain() {
        val tracker = LiveArenaTracker()
        val initial = sample(first = 150, second = 100)
        tracker.receive(ArenaPacket.Sample(initial), 0.0)
        tracker.receive(ArenaPacket.Sample(sample(first = 100, second = 50)), 1.0)
        assertEquals(initial, tracker.current(1.0))
        val final = sample(first = 150, second = 125, phase = "final", round = 0, seconds = 0)
        tracker.receive(ArenaPacket.Sample(final), 10.0)
        tracker.receive(ArenaPacket.Sample(sample(first = 200, second = 125)), 11.0)
        assertEquals(final, tracker.current(11.0))
    }
    @Test fun pausedPacketsKeepPrivateStateAndFrozenHeartbeatUntilResumeOrStop() {
        val countdown = sample(round = 0, phase = "paused-start", seconds = 2)
        val choosing = sample(first = 150, second = 100, phase = "paused-call", seconds = 61, ready = 1)
        val reveal = sample(first = 200, second = 100, phase = "paused-reveal", seconds = 58)
        listOf(countdown, choosing, reveal).forEach {
            assertEquals(it, assertIs<ArenaPacket.Sample>(parseArenaPacket(it.encode())).state)
        }
        listOf("a|2|paused-start|1|3|0|0|0", "a|2|paused-call|1|75|2|0|0",
            "a|2|paused-reveal|1|75|1|0|0", "a|2|paused-final|0|0|0|0|0")
            .forEach { assertNull(parseArenaPacket(it), it) }
        val tracker = LiveArenaTracker()
        tracker.receive(ArenaPacket.Sample(choosing), 0.0)
        for (t in 1..16) tracker.receive(ArenaPacket.Sample(choosing), t * 1_000.0)
        assertEquals(choosing, tracker.current(16_000.0))
        tracker.receive(ArenaPacket.Sample(choosing.copy(seconds = 60)), 16_100.0)
        assertEquals(choosing, tracker.current(16_100.0))
        val resumed = choosing.copy(phase = "call")
        tracker.receive(ArenaPacket.Sample(resumed), 16_200.0)
        assertEquals(resumed, tracker.current(16_200.0))
        tracker.receive(ArenaPacket.Sample(reveal), 16_300.0)
        assertEquals(reveal, tracker.current(16_300.0))
        tracker.receive(ArenaPacket.Stop("a"), 16_500.0)
        assertNull(tracker.current(16_500.0))
    }
}
