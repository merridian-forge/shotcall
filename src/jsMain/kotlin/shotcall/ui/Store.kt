package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.events.Event
import org.w3c.dom.StorageEvent
import shotcall.game.Entry
import shotcall.game.Leaderboard
import shotcall.game.TournamentState
import shotcall.game.DuelRecord
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * Keeps the leaderboard, tournament state and the sound preference on this machine.
 * Some embeds forbid storage; the game then keeps everything in memory for the visit.
 */
class Store(
    private val durableRead: (String) -> String? = { window.localStorage.getItem(it) },
    private val durableWrite: (String, String) -> Unit = { key, value -> window.localStorage.setItem(key, value) },
) {
    private val memory = mutableMapOf<String, String>()
    private var onUpdate: ((Leaderboard) -> Unit)? = null
    private var observeResultRemovals = false
    private var onTournamentUpdate: ((TournamentState) -> Unit)? = null

    // Isolate this window's pending scores from other tabs.
    // window.name persists across reloads in the same tab.
    private val windowId: String = try {
        if (window.name.startsWith("shotcall_")) {
            window.name
        } else {
            val newId = "shotcall_" + Random.nextInt(1_000_000)
            window.name = newId
            newId
        }
    } catch (_: Throwable) {
        "memory"
    }

    private val pendingKey = "$PENDING_SCORE.$windowId"
    private val json = Json { ignoreUnknownKeys = true }

    var board: Leaderboard = Leaderboard.EMPTY
        private set

    var tournament: TournamentState = TournamentState()
        private set

    var pendingScore: String? = read(pendingKey)
        set(value) {
            field = value
            if (value == null) removeFromStorage(pendingKey) else write(pendingKey, value)
        }

    var musicEnabled: Boolean = read(MUSIC) == "1"
        set(value) {
            field = value
            if (value) write(MUSIC, "1") else removeFromStorage(MUSIC)
        }

    var muted: Boolean = read(MUTED) == "1"
        set(value) {
            field = value
            write(MUTED, if (value) "1" else "0")
        }

    init {
        loadAll()
        try {
            window.addEventListener("storage", { event: Event ->
                val storageEvent = event as StorageEvent
                val key = storageEvent.key
                if (observeResultRemovals && storageEvent.newValue == null &&
                    (key == null || key == BOARD || key == TOURNAMENT ||
                        key.startsWith(ENTRY_PREFIX) || key.startsWith(DUEL_PREFIX))
                ) {
                    val previous = tournament
                    loadAll()
                    if (tournament != previous) onTournamentUpdate?.invoke(tournament)
                    return@addEventListener
                }
                if (key == null) return@addEventListener
                when {
                    key == BOARD -> reload()
                    key == TOURNAMENT -> reloadTournament()
                    key.startsWith(ENTRY_PREFIX) -> {
                        val text = storageEvent.newValue
                        if (text != null) {
                            try {
                                val entry = json.decodeFromString(Entry.serializer(), text)
                                board = board.add(entry)
                                tournament = tournament.withEntry(entry)
                                onUpdate?.invoke(board)
                                onTournamentUpdate?.invoke(tournament)
                            } catch (_: Throwable) {}
                        }
                    }
                    key.startsWith(DUEL_PREFIX) -> {
                        val text = storageEvent.newValue
                        if (text != null) {
                            try {
                                val duel = json.decodeFromString(DuelRecord.serializer(), text)
                                tournament = tournament.withDuel(duel)
                                onTournamentUpdate?.invoke(tournament)
                            } catch (_: Throwable) {}
                        }
                    }
                }
            })
        } catch (_: Throwable) {}
    }

    private fun forEachStoredResult(onEntry: (Entry) -> Unit, onDuel: ((DuelRecord) -> Unit)? = null) {
        try {
            val storage = window.localStorage
            for (i in 0 until storage.length) {
                val key = storage.key(i) ?: continue
                if (!key.startsWith(ENTRY_PREFIX) && (onDuel == null || !key.startsWith(DUEL_PREFIX))) continue
                val text = storage.getItem(key) ?: continue
                try {
                    if (key.startsWith(ENTRY_PREFIX)) onEntry(json.decodeFromString(Entry.serializer(), text))
                    else onDuel?.invoke(json.decodeFromString(DuelRecord.serializer(), text))
                } catch (_: Throwable) {
                    // A broken stored result does not hide any other runs.
                }
            }
        } catch (_: Throwable) {
            // Storage might be unavailable.
        }
    }

    /** Current stored solo results, even if a storage event from another tab is still queued. */
    fun soloBoardSnapshot(): Leaderboard {
        val entries = Leaderboard.decode(read(BOARD)).entries.toMutableList()
        forEachStoredResult({ entries.add(it) })
        return Leaderboard.of(entries)
    }

    private fun loadAll() {
        val entries = Leaderboard.decode(read(BOARD)).entries.toMutableList()
        var tournamentState = TournamentState.decode(read(TOURNAMENT))
        forEachStoredResult({ entries.add(it) }, { tournamentState = tournamentState.withDuel(it) })
        board = Leaderboard.of(entries)
        tournament = tournamentState.copy(board = board.entries.take(TournamentState.CAPACITY))
    }

    fun subscribe(callback: (Leaderboard) -> Unit) {
        onUpdate = callback
    }

    fun subscribeTournament(observeResultRemovals: Boolean = false, callback: (TournamentState) -> Unit) {
        this.observeResultRemovals = observeResultRemovals
        onTournamentUpdate = callback
    }

    private fun reload() {
        val next = Leaderboard.of(board.entries + Leaderboard.decode(read(BOARD)).entries)
        if (next.entries != board.entries) {
            board = next
            tournament = tournament.copy(board = board.entries.take(TournamentState.CAPACITY))
            onUpdate?.invoke(board)
            onTournamentUpdate?.invoke(tournament)
        }
    }

    private fun reloadTournament() {
        val next = tournament.merge(TournamentState.decode(read(TOURNAMENT)))
            .copy(board = board.entries.take(TournamentState.CAPACITY))
        if (next != tournament) {
            tournament = next
            onTournamentUpdate?.invoke(tournament)
        }
    }

    /** Looks up the event itself, even when it no longer fits in the displayed ranking. */
    fun savedEntry(id: String): Entry? {
        if (id.isEmpty()) return null
        return try {
            durableRead(ENTRY_PREFIX + id)?.let { json.decodeFromString(Entry.serializer(), it) }
                ?.takeIf { it.id == id }
        } catch (_: Throwable) {
            null
        }
    }

    /** Returns the first saved entry for this run, or null if nothing was saved durably. */
    fun record(entry: Entry): Entry? {
        val candidate = if (entry.id.isEmpty()) entry.copy(id = generateId()) else entry
        val committed = savedEntry(candidate.id) ?: candidate.also {
            if (!tryDurableWrite(ENTRY_PREFIX + it.id, json.encodeToString(Entry.serializer(), it))) return null
        }
        board = board.add(committed)
        tournament = tournament.withEntry(committed)
        onUpdate?.invoke(board)
        onTournamentUpdate?.invoke(tournament)
        return committed
    }

    fun recordDuel(record: DuelRecord): Boolean {
        val candidate = if (record.id.isEmpty()) record.copy(id = generateId()) else record
        val key = DUEL_PREFIX + candidate.id
        val committed = try {
            durableRead(key)?.let { json.decodeFromString(DuelRecord.serializer(), it) }
        } catch (_: Throwable) {
            return false
        } ?: candidate.also {
            if (!tryDurableWrite(key, json.encodeToString(DuelRecord.serializer(), it))) return false
        }
        tournament = tournament.withDuel(committed)
        onTournamentUpdate?.invoke(tournament)
        return true
    }

    private fun tryDurableWrite(key: String, value: String): Boolean = try {
        durableWrite(key, value)
        true
    } catch (_: Throwable) {
        false
    }

    fun generateId(): String =
        Random.nextLong().toString(36) + Random.nextLong().toString(36)

    private fun read(key: String): String? =
        try {
            window.localStorage.getItem(key) ?: memory[key]
        } catch (_: Throwable) {
            memory[key]
        }

    private fun write(key: String, value: String) {
        memory[key] = value
        try {
            window.localStorage.setItem(key, value)
        } catch (_: Throwable) {
            // Storage is unavailable or full: the value stays in memory.
        }
    }

    private fun removeFromStorage(key: String) {
        memory.remove(key)
        try {
            window.localStorage.removeItem(key)
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val BOARD = "shotcall.board.v1"
        const val TOURNAMENT = "shotcall.tournament.v1"
        const val ENTRY_PREFIX = "shotcall.entry."
        const val DUEL_PREFIX = "shotcall.duel."
        const val MUSIC = "shotcall.music"
        const val MUTED = "shotcall.muted"
        const val PENDING_SCORE = "shotcall.pending"
    }
}
