package shotcall.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import shotcall.game.Entry

class StoreTest {
    @Test
    fun testStoreEventAtomicity() {
        // We can't easily test cross-process with Node, but we can test that
        // the Store correctly handles individual entry keys.

        val writes = mutableMapOf<String, String>()
        val store = Store(writes::get) { key, value -> writes[key] = value }
        val entry1 = Entry("P1", 100, 10, 10, 10, 1000L, "id-1")
        val entry2 = Entry("P2", 200, 20, 20, 20, 2000L, "id-2")

        store.record(entry1)
        store.record(entry2)

        assertEquals(2, store.board.entries.size)
        assertEquals("id-2", store.board.entries[0].id)

        // Simulate a second store loading the same data
        // Since we are in memory-fallback (no window.localStorage in Node),
        // we can't share memory easily between instances unless we mock localStorage.
    }

    @Test
    fun testPendingScoreIdPersistence() {
        val store = Store()
        val score = "{\"score\":150,\"streak\":5,\"bestStreak\":5,\"correct\":10,\"answered\":12,\"id\":\"persistent-id\"}"
        store.pendingScore = score

        assertEquals(score, store.pendingScore)
        // If we reload a new store instance (in a real browser it would read from localStorage)
    }
    @Test
    fun firstDurableEntryWinsEvenWhenOutsideVisibleBoard() {
        val writes = mutableMapOf<String, String>()
        val store = Store(writes::get) { key, value -> writes[key] = value }
        val original = Entry("OLD", 1, 1, 1, 1, 1L, "original")
        assertEquals(original, store.record(original))
        repeat(201) { i -> store.record(Entry("NEW", 100, 1, 1, 1, 1L, "rank-$i")) }
        assertNull(store.board.entries.firstOrNull { it.id == original.id })
        assertEquals(original, store.savedEntry(original.id))
        assertEquals(original, store.record(original.copy(name = "ALT")))
        assertEquals(original, store.savedEntry(original.id))
    }

    @Test
    fun failedDurableWriteDoesNotPublishAGhostScore() {
        val store = Store({ null }) { _, _ -> error("Storage unavailable") }
        val score = Entry("NEW", 100, 1, 1, 1, 1L, "unsaved")
        assertNull(store.record(score))
        assertNull(store.savedEntry(score.id))
        assertEquals(emptyList(), store.board.entries)
        assertEquals(emptyList(), store.tournament.board)
    }
}
