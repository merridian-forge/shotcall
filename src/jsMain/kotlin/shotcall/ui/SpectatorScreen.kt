package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import shotcall.game.TournamentState
import shotcall.game.Leaderboard

class SpectatorScreen(private val app: App) : Screen {
    private lateinit var boardBody: HTMLElement
    private lateinit var duelsBody: HTMLElement
    private lateinit var backdrop: MapView
    private var frame: Int? = null

    override val element: HTMLElement = el("main", "spectator") {
        val table = add("canvas", "title-map") as HTMLCanvasElement
        table.setAttribute("aria-hidden", "true")
        backdrop = MapView(table, app.map, app.reducedMotion)

        add("div", "spectator-layout") {
            add("section", "board") {
                add("h2", text = "Leaderboard")
                boardBody = add("div", "board-body")
            }
            add("section", "duels") {
                add("h2", text = "Recent Duels")
                duelsBody = add("div", "duels-body")
            }
        }
    }

    init {
        refresh(app.store.tournament)
        app.store.subscribeTournament { state ->
            refresh(state)
        }
        frame = window.requestAnimationFrame(::animate)
    }

    private fun refresh(state: TournamentState) {
        boardBody.clear()
        boardBody.scoreList(Leaderboard.of(state.board), 12, empty = "Waiting for participants...")

        duelsBody.clear()
        if (state.recentDuels.isEmpty()) {
            duelsBody.add("p", "empty", "No duels yet. Start a 2-player game to see results here!")
        } else {
            state.recentDuels.forEach { duel ->
                duelsBody.add("div", "duel-card") {
                    add("div", "duel-scores") {
                        add("span", "p1-score" + if (duel.winner == 1) " is-winner" else "", duel.player1Score.grouped())
                        add("span", "vs", "VS")
                        add("span", "p2-score" + if (duel.winner == 2) " is-winner" else "", duel.player2Score.grouped())
                    }
                    val winnerText = when(duel.winner) {
                        1 -> "Player 1 wins"
                        2 -> "Player 2 wins"
                        else -> "Draw"
                    }
                    add("p", "duel-winner", winnerText)
                }
            }
        }
    }

    private fun animate(timeMs: Double) {
        val pool = app.scenarios
        if (pool.isNotEmpty()) {
            val slot = (timeMs / SLOT_MS).toInt()
            backdrop.draw(pool[slot % pool.size], timeMs, null)
        } else {
            backdrop.draw(null, timeMs)
        }
        frame = window.requestAnimationFrame(::animate)
    }

    override fun dispose() {
        frame?.let(window::cancelAnimationFrame)
        frame = null
    }

    private companion object {
        const val SLOT_MS = 5_000.0
    }
}
