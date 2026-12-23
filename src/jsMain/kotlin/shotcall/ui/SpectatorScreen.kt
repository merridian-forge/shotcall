package shotcall.ui

import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import shotcall.game.DuelRecord
import shotcall.game.Leaderboard
import shotcall.game.TournamentState
import shotcall.game.makeClockFlip

/** A read-only second screen. Live summary and completed results stay in the same browser. */
class SpectatorScreen(private val app: App) : Screen {
    private lateinit var boardBody: HTMLElement
    private lateinit var live: LiveArenaBoard
    private lateinit var duelsBody: HTMLElement
    private lateinit var announcement: HTMLElement
    private lateinit var backdrop: MapView
    private var displayed: List<DuelRecord> = emptyList()
    private var frame: Int? = null
    private val resize: (Event) -> Unit = { drawBackdrop() }

    override val element: HTMLElement = el("main", "spectator") {
        val table = add("canvas", "title-map") as HTMLCanvasElement
        table.setAttribute("aria-hidden", "true")
        backdrop = MapView(table, app.map, reducedMotion = true)

        add("header", "arena-header") {
            add("div") {
                add("p", "eyebrow", "Shotcall · Spectator")
                add("h1", "arena-title", "Arena board")
            }
            add("p", "arena-source", "This browser only · Live rounds and completed results")
        }

        add("section", "arena-panel live-arena") {
            add("h2", text = "Live run")
            live = LiveArenaBoard(add("div", "live-arena-body"))
        }

        add("div", "spectator-layout") {
            add("section", "duels arena-panel") {
                add("h2", text = "Duel results")
                duelsBody = add("div", "duels-body")
                announcement = add("p", "arena-announcement") {
                    setAttribute("role", "status")
                    setAttribute("aria-atomic", "true")
                }
            }
            add("section", "board arena-panel") {
                add("h2", text = "Leaderboard")
                boardBody = add("div", "board-body")
            }
        }
    }

    init {
        val state = app.store.tournament
        displayed = state.recentDuels
        refresh(state)
        app.store.subscribeTournament(observeResultRemovals = true, callback = ::refresh)
        window.addEventListener("resize", resize)
        drawBackdrop()
    }

    private fun drawBackdrop() {
        frame?.let(window::cancelAnimationFrame)
        frame = window.requestAnimationFrame {
            frame = null
            backdrop.draw(null, 0.0)
        }
    }

    private fun refresh(state: TournamentState) {
        boardBody.clear()
        boardBody.scoreList(Leaderboard.of(state.board), 12, empty = "Waiting for participants...")

        // Keep the existing disclosure (and keyboard focus) on leaderboard-only updates.
        if (duelsBody.firstChild != null && displayed == state.recentDuels) return

        duelsBody.clear()
        if (state.recentDuels.isEmpty()) {
            duelsBody.add("div", "arena-empty") {
                add("p", "arena-kicker", "Next up")
                add("p", "arena-empty-title", "No completed duels yet")
                add("p", text = "Live solo and duel matches appear above in stand mode. Only finished duels are recorded here.")
            }
        } else {
            state.recentDuels.forEachIndexed { index, duel ->
                duelsBody.add("div", "duel-card" + if (index == 0) " arena-feature" else "") {
                    if (index == 0) add("p", "arena-kicker", "Latest completed duel")
                    add("div", "duel-scores") {
                        seat(1, duel.player1Score, duel.winner)
                        add("span", "vs", "VS").setAttribute("aria-hidden", "true")
                        seat(2, duel.player2Score, duel.winner)
                    }
                    add("p", "duel-winner", winnerText(duel))
                    if (index == 0) decisionRecap(duel)
                }
            }
        }

        val previous = displayed
        displayed = state.recentDuels
        val latest = displayed.firstOrNull()
        if (latest != previous.firstOrNull()) {
            announcement.textContent = latest?.takeUnless { it in previous }?.let {
                "Duel complete. ${winnerText(it)}. Player 1: ${it.player1Score.grouped()}. Player 2: ${it.player2Score.grouped()}."
            } ?: ""
        }
    }

    private fun HTMLElement.decisionRecap(duel: DuelRecord) {
        val recap = duel.clockRecap?.takeIf { it.roundNumber > 0 } ?: return
        val scenario = app.scenarios.firstOrNull { it.id == recap.scenarioId } ?: return
        val card = makeClockFlip(app.map, scenario) ?: return
        add("details", "arena-decision-recap") {
            add("summary", "arena-kicker", "Previous result · Decision recap · Round ${recap.roundNumber}")
            add("h3", text = "Same route, different call")
            add("p", text = card.routeNames.joinToString(" → ") +
                " · ${card.route.seconds} s travel + ${card.actionSeconds} s to ${card.objective} = ${card.requiredSeconds} s")
            compareClocks(card)
            add("p", text = "${card.scenario.clock} s: ${card.originalCall}")
            add("p", text = "${card.changedSeconds} s: ${card.bestCall}")
        }
    }

    private fun HTMLElement.seat(number: Int, score: Int, winner: Int) {
        add("div", "arena-seat arena-seat-$number") {
            add("span", "arena-seat-label", "Player $number")
            add("span", "p$number-score" + if (number == winner) " is-winner" else "", score.grouped())
        }
    }

    private fun winnerText(duel: DuelRecord) = when (duel.winner) {
        1 -> "Player 1 wins"
        2 -> "Player 2 wins"
        else -> "Draw"
    }

    override fun dispose() {
        live.close()
        window.removeEventListener("resize", resize)
        frame?.let(window::cancelAnimationFrame)
        frame = null
    }
}
