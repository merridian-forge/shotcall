package shotcall.ui

import kotlinx.browser.window
import shotcall.game.Entry
import shotcall.game.Leaderboard

/**
 * Keeps the leaderboard and the sound preference on this machine.
 * Some embeds forbid storage; the game then keeps everything in memory for the visit.
 */
class Store {
    private val memory = mutableMapOf<String, String>()

    var board: Leaderboard = Leaderboard.decode(read(BOARD))
        private set

    var muted: Boolean = read(MUTED) == "1"
        set(value) {
            field = value
            write(MUTED, if (value) "1" else "0")
        }

    fun record(entry: Entry) {
        // Another tab may have saved scores since this one loaded: merge with what is stored now.
        board = Leaderboard.of((Leaderboard.decode(read(BOARD)).entries + board.entries + entry).distinct())
        write(BOARD, board.encode())
    }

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

    private companion object {
        const val BOARD = "shotcall.board.v1"
        const val MUTED = "shotcall.muted"
    }
}
