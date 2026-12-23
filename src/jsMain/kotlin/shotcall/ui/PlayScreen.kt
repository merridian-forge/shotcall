package shotcall.ui

import kotlin.math.ceil
import kotlin.random.Random
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent
import shotcall.game.BoothIdle
import shotcall.game.Deck
import shotcall.game.Outcome
import shotcall.game.OperatorClock
import shotcall.game.Phase
import shotcall.game.PlayerScore
import shotcall.game.Session
import shotcall.model.Economy
import shotcall.model.RelayState
import shotcall.model.Scenario
import shotcall.model.Side
import shotcall.model.corridorMapText
import shotcall.model.tacticalMapText

/** One run, for one or two players. With [demo] the game plays by itself until somebody touches it. */
class PlayScreen(private val app: App, private val players: Int, private val demo: Boolean) : Screen {
    private val rules = app.rules
    private val random = Random(app.epochNow())
    private val activeClock = OperatorClock()
    private val createdAt = activeClock.activeTime(app.now())
    private val canPause = !demo && app.publishesStandLive
    private val countdownMs = if (demo) 0L else COUNTDOWN_MS

    private val live = if (!demo && app.publishesStandLive) LiveArenaRun() else null
    private var session: Session? = null
    private var boothIdle: BoothIdle? = null
    private var shown: Phase? = null
    private var scenario: Scenario? = null
    private var disposed = false
    private var frameRequest: Int? = null
    private var exitTimer: Int? = null
    private var duelExit: HTMLButtonElement? = null
    private var pauseButton: HTMLButtonElement? = null
    private var pauseLabel: HTMLElement? = null
    private var pauseSymbol: HTMLElement? = null
    private var pauseCurtain: HTMLElement? = null
    private var lastTick = -1
    private var botCallAt = 0L
    private var botSlot = 0

    private val panels = mutableListOf<Panel>()
    private val scoreViews = mutableListOf<ScoreView>()
    private lateinit var timeText: HTMLElement
    private lateinit var timeFill: HTMLElement
    private lateinit var facts: HTMLElement
    private lateinit var prompt: HTMLElement
    private lateinit var why: HTMLElement
    private lateinit var canvas: HTMLCanvasElement
    private var mapFacts: HTMLElement? = null
    private lateinit var overlay: HTMLElement
    private lateinit var overlayFigure: HTMLElement
    private lateinit var overlayText: HTMLElement

    override val element: HTMLElement = el("main", "play" + (if (players == 2) " duel" else "") + (if (demo) " demo" else "") + (if (canPause) " operator-enabled" else "")) {
        add("header", "hud") {
            scoreViews += scoreView(if (players == 2) "Player 1" else "Score")
            add("div", "hud-clock") {
                timeText = add("span", "hud-time", clock((rules.sessionMs / 1000).toInt()))
                add("div", "bar") { timeFill = add("div", "fill") }
            }
            if (players == 2) scoreViews += scoreView("Player 2")
            if (players == 1 || !demo) add("div", "hud-side") {
                if (canPause) {
                    pauseButton = button("ghost operator-pause", onPress = ::toggleOperatorPause) {
                        setAttribute("aria-label", "Pause booth run")
                        setAttribute("aria-pressed", "false")
                        pauseSymbol = add("span", "operator-pause-symbol", "Ⅱ") { setAttribute("aria-hidden", "true") }
                        pauseLabel = add("span", "operator-pause-label", "Pause")
                    }
                }
                if (players == 2) {
                    duelExit = button("ghost duel-quit", onPress = app::leaveDuel) {
                        setAttribute("aria-label", "Quit duel")
                        add("span", text = "Quit")
                        add("kbd", text = "Esc")
                    }
                } else if (!demo) button("ghost", onPress = app::showTitle) {
                    add("span", text = "Quit")
                    add("kbd", text = "Esc")
                }
            }
        }
        add("section", "brief") {
            facts = add("div", "facts")
            prompt = add("p", "prompt") { if (!demo) setAttribute("aria-live", "polite") }
            why = add("p", "why") { if (!demo) setAttribute("aria-live", "polite") }
        }
        add("div", "stage") {
            if (players == 2) panels += panel(0, "Player 1", LEFT_KEYS)
            add("div", "map-frame") {
                canvas = add("canvas", "map") {
                    setAttribute("role", "img")
                    if (demo) {
                        setAttribute("aria-hidden", "true")
                    } else {
                        setAttribute("aria-label", "Tactical map")
                        setAttribute("aria-describedby", "tactical-map-facts tactical-map-corridors")
                    }
                } as HTMLCanvasElement
                if (!demo) {
                    // A hidden element referenced by aria-describedby supplies the image description
                    // without an extra tab stop, duplicate text node or live announcement.
                    mapFacts = add("p", text = "Waiting for the round.") {
                        id = "tactical-map-facts"
                        setAttribute("hidden", "")
                    }
                    add("p", text = app.map.corridorMapText()) {
                        id = "tactical-map-corridors"
                        setAttribute("hidden", "")
                    }
                }
                add("ul", "legend") {
                    add("li", "legend-us", "Your team")
                    add("li", "legend-them", "Opponents")
                    add("li", "legend-unseen", "Last seen here")
                    add("li", "legend-relay", "Relay")
                    add("li", "legend-rules", app.map.rules.let { "Arm ${it.armSeconds} s · Disarm ${it.disarmSeconds} s · Fuse ${it.fuseSeconds} s" })
                }
            }
            panels += if (players == 2) panel(1, "Player 2", RIGHT_KEYS) else panel(0, "Your call", LEFT_KEYS)
        }
        overlay = add("div", "overlay") {
            overlayFigure = add("div", "overlay-figure")
            overlayText = add("p", "overlay-text")
        }
        if (canPause) {
            pauseCurtain = add("div", "operator-pause-curtain") {
                setAttribute("hidden", "")
                setAttribute("role", "status")
                setAttribute("aria-live", "polite")
                add("div", "operator-pause-card") {
                    add("p", "eyebrow", "Stand operator")
                    add("strong", "operator-pause-title", "PAUSED")
                    add("p", text = "Both clocks are frozen. Choices are hidden until the operator resumes.")
                    add("p", "operator-pause-help", "Resume the same run, or Quit without recording a score.")
                }
            }
        }
        if (demo) add("div", "demo-banner") {
            add("div", "demo-intro") {
                add("p", "eyebrow", "Demo · no score")
                add("strong", text = "Shotcall")
                add("p", text = "Read the map. Pick one of three calls before time runs out.")
            }
            add("div", "demo-actions") {
                button("primary demo-start", "Play now", onPress = { app.play(1) })
                button("ghost demo-menu", "Stand menu", onPress = app::showTitle)
            }
        }
    }

    private val mapView = MapView(canvas, app.map, app.reducedMotion, compactTimedLabels = !demo)

    /** Time of the frame being drawn, and of the frame the right call started to play out on the map. */
    private var frameTime = 0.0
    private var playedFrom: Double? = null

    init {
        frameRequest = window.requestAnimationFrame(::frame)
    }

    override fun onKey(event: KeyboardEvent): Boolean {
        if (demo) {
            if (event.repeat) return false
            return when (event.code) {
                "Escape" -> true.also { app.showTitle() }
                "Enter", "NumpadEnter", "Space" -> {
                    if (document.activeElement?.tagName == "BUTTON") false
                    else true.also { app.play(1) }
                }
                else -> false
            }
        }
        if (event.code == "Escape") {
            // The final overlay is already a completed duel; let its result and record open.
            if (players == 2 && session?.finished == true) return true
            if (players == 2) app.leaveDuel() else app.showTitle()
            return true
        }
        if (event.repeat) return false
        val (player, slot) = keyFor(event.code) ?: return false
        press(player, slot)
        return true
    }

    /** Leaving the tab is still an abandonment, never an implicit operator pause. */
    override fun onHidden() {
        if (session?.finished != true) app.showTitle()
    }

    override fun dispose() {
        live?.close()
        if (!demo) app.sound.stopMusic()
        disposed = true
        frameRequest?.let(window::cancelAnimationFrame)
        exitTimer?.let(window::clearTimeout)
        frameRequest = null
        exitTimer = null
    }

    private fun keyFor(code: String): Pair<Int, Int>? {
        val left = LEFT_CODES.indexOf(code)
        if (left >= 0) return 0 to left
        val numpad = NUMPAD_CODES.indexOf(code)
        val right = RIGHT_CODES.indexOf(code)
        return when {
            players == 1 && numpad >= 0 -> 0 to numpad
            players == 2 && right >= 0 -> 1 to right
            players == 2 && numpad >= 0 -> 1 to numpad
            else -> null
        }
    }

    private fun press(player: Int, slot: Int) {
        val current = session ?: return
        if (activeClock.paused) return
        val now = activeClock.activeTime(app.now())
        if (leaveAbandonedRun(current, now)) return
        if (current.call(player, slot, now)) boothIdle?.acceptedCall(now)
        sync(current)
    }

    private fun frame(time: Double) {
        val now = activeClock.activeTime(app.now())
        if (activeClock.paused) samplePaused(now) else advanceGame(now)
        if (disposed) return
        frameTime = if (canPause) now.toDouble() else time
        if (!activeClock.paused) mapView.draw(scenario, frameTime, playedFrom?.let { frameTime - it })
        frameRequest = window.requestAnimationFrame(::frame)
    }

    private fun advanceGame(now: Long) {
        val current = session
        if (current == null) {
            val left = countdownMs - (now - createdAt)
            if (left <= 0) begin(now) else {
                countdown(left)
                live?.sample(players, "start", 0, ceil(left / 1000.0).toInt(), 0)
            }
        } else if (!current.finished) {
            if (leaveAbandonedRun(current, now)) return
            if (demo) bot(current, now)
            current.advance(now)
            sync(current)
            if (disposed) return
            timers(current, now)
        }
    }

    private fun toggleOperatorPause() {
        if (!canPause || disposed || session?.finished == true) return
        val wall = app.now()
        if (activeClock.paused) {
            activeClock.resume(wall)
            showPaused(false)
            if (session != null) app.sound.startMusic()
            advanceGame(activeClock.activeTime(wall))
        } else {
            // Settle any deadline already reached at the click; never pause a completed run.
            advanceGame(activeClock.activeTime(wall))
            if (disposed || session?.finished == true) return
            activeClock.pause(wall)
            app.sound.stopMusic()
            showPaused(true)
            samplePaused(activeClock.activeTime(wall))
        }
    }

    private fun showPaused(paused: Boolean) {
        element.toggle("is-operator-paused", paused)
        pauseButton?.setAttribute("aria-label", if (paused) "Resume booth run" else "Pause booth run")
        pauseButton?.setAttribute("aria-pressed", paused.toString())
        pauseLabel?.textContent = if (paused) "Resume" else "Pause"
        pauseSymbol?.textContent = if (paused) "▶" else "Ⅱ"
        if (paused) pauseCurtain?.removeAttribute("hidden") else pauseCurtain?.setAttribute("hidden", "")
        for (selector in listOf(".brief", ".stage")) {
            val part = element.querySelector(selector)
            if (paused) part?.setAttribute("inert", "") else part?.removeAttribute("inert")
        }
        val phase = session?.phase
        panels.forEach { panel ->
            panel.available(!paused && phase is Phase.Deciding && panel.player !in phase.calls)
        }
    }

    /** Keep a heartbeat while paused; use the frozen active clock, not the heartbeat's wall clock. */
    private fun samplePaused(now: Long) {
        val current = session
        if (current == null) {
            val left = (countdownMs - (now - createdAt)).coerceAtLeast(1)
            live?.sample(players, "paused-start", 0, ceil(left / 1000.0).toInt(), 0)
            return
        }
        val seconds = ceil(current.remainingMs(now) / 1000.0).toInt()
        val scores = current.scores.map { it.score }
        when (val phase = current.phase) {
            is Phase.Deciding -> live?.sample(players, "paused-call", phase.number + 1, seconds, phase.calls.size, scores)
            is Phase.Reveal -> live?.sample(players, "paused-reveal", phase.number + 1, seconds, 0, scores)
            else -> Unit
        }
    }

    private fun leaveAbandonedRun(current: Session, now: Long): Boolean {
        if (current.finished || boothIdle?.shouldLeave(now, current.endsAt) != true) return false
        app.showTitle()
        return true
    }

    private fun countdown(leftMs: Long) {
        val seconds = ceil(leftMs / 1000.0).toInt()
        overlay.toggle("is-on", true)
        if (overlayFigure.textContent != seconds.toString()) {
            overlayFigure.textContent = seconds.toString()
            overlayText.textContent = if (players == 2)
                "Check the team goal and clock. Left: 1 2 3. Right: 8 9 0."
            else
                "Check the team goal and clock. Tap one call or press 1, 2, or 3."
            app.sound.tick()
        }
    }

    private fun begin(now: Long) {
        overlay.toggle("is-on", false)
        if (app.boothMode && !demo) boothIdle = BoothIdle(now)
        val ids = List(players) { app.store.generateId() }
        session = Session(rules, Deck(app.scenarios, random.nextLong()), players, now, ids).also(::sync)
        if (!demo) {
            app.sound.start()
            app.sound.startMusic()
        }
    }

    /** Brings the page in line with the session after anything that may have changed its phase. */
    private fun sync(current: Session) {
        val phase = current.phase
        val previous = shown
        if (phase === previous) return
        shown = phase
        when (phase) {
            is Phase.Deciding -> {
                if (previous is Phase.Deciding && previous.number == phase.number) {
                    panels.forEach { if (it.player in phase.calls) it.lock() }
                } else {
                    present(phase)
                }
            }
            is Phase.Reveal -> reveal(current, phase)
            Phase.Finished -> finish(current)
        }
    }

    private fun present(phase: Phase.Deciding) {
        val next = phase.presentation.scenario
        scenario = next
        brief(next)
        prompt.textContent = next.prompt
        why.textContent = ""
        element.toggle("is-reveal", false)
        playedFrom = null
        panels.forEach { it.offer(phase.presentation.calls) }
        if (demo) {
            botCallAt = phase.startedAt + random.nextLong(BOT_FASTEST_MS, BOT_SLOWEST_MS)
            botSlot = if (random.nextDouble() < BOT_ACCURACY) phase.presentation.bestSlot else random.nextInt(phase.presentation.calls.size)
        }
    }

    private fun reveal(current: Session, phase: Phase.Reveal) {
        // A reveal can arrive without its situation having been drawn, when a slow frame skipped past it.
        if (scenario?.id != phase.presentation.scenario.id) {
            scenario = phase.presentation.scenario
            brief(phase.presentation.scenario)
            prompt.textContent = phase.presentation.scenario.prompt
            panels.forEach { it.offer(phase.presentation.calls) }
        }
        element.toggle("is-reveal", true)
        playedFrom = frameTime
        why.textContent = phase.presentation.scenario.why
        panels.forEach { it.verdict(phase.presentation.bestSlot, phase.outcomes[it.player]) }
        scoreViews.forEachIndexed { player, view -> view.show(current.scores[player].score, rules.multiplier(current.scores[player].streak)) }
        if (!demo) {
            val best = phase.outcomes.withIndex().filter { it.value.correct }.maxOfOrNull { current.scores[it.index].streak }
            if (best != null) app.sound.right(rules.multiplier(best - 1)) else app.sound.wrong()
        }
    }

    private fun finish(current: Session) {
        live?.sample(players, "final", 0, 0, 0, current.scores.map { it.score })
        timeText.textContent = clock(0)
        timeFill.style.width = "0%"
        panels.forEach { it.close() }
        duelExit?.disabled = true
        pauseButton?.disabled = true
        if (demo) {
            app.showTitle()
            return
        }
        app.sound.stopMusic()
        app.sound.finish()
        overlay.toggle("is-on", true)
        overlayFigure.textContent = "Time"
        overlayText.textContent = ""
        val scores = current.scores

        // Save pending score for recovery if it's a solo run
        if (players == 1) {
            app.store.pendingScore = Json.encodeToString(PlayerScore.serializer(), scores[0])
        }

        val review = current.review
        exitTimer = window.setTimeout({
            if (players == 2) app.showDuelResult(scores, review) else app.showResult(scores[0], review)
        }, FINISH_PAUSE_MS)
    }

    private fun timers(current: Session, now: Long) {
        val left = current.remainingMs(now)
        val seconds = ceil(left / 1000.0).toInt()
        timeText.textContent = clock(seconds)
        timeFill.style.width = "${left * 100.0 / rules.sessionMs}%"
        element.toggle("is-ending", seconds <= ENDING_SECONDS)
        if (!demo) app.sound.hurry(seconds <= HURRY_SECONDS)
        if (!demo && seconds in 1..ENDING_SECONDS && seconds != lastTick) {
            lastTick = seconds
            app.sound.tick()
        }
        val phase = current.phase
        when (phase) {
            is Phase.Deciding -> live?.sample(players, "call", phase.number + 1, seconds, phase.calls.size, current.scores.map { it.score })
            is Phase.Reveal -> live?.sample(players, "reveal", phase.number + 1, seconds, 0, current.scores.map { it.score })
            else -> Unit
        }
        if (phase is Phase.Deciding) {
            val share = (phase.deadline - now).coerceAtLeast(0) * 100.0 / rules.decisionMs
            panels.forEach { it.time(share) }
        }
    }

    private fun bot(current: Session, now: Long) {
        val phase = current.phase
        if (phase is Phase.Deciding && now >= botCallAt) {
            repeat(players) { current.call(it, botSlot, now) }
        }
    }

    private fun brief(s: Scenario) {
        mapFacts?.textContent = app.map.tacticalMapText(s)
        facts.clear()
        val armed = s.relay.state == RelayState.ARMED
        val attack = s.side == Side.ATTACK
        facts.add("span", "badge team-goal " + if (attack) "attack" else "defense", when {
            attack && armed -> "Attack: protect the relay"
            attack -> "Attack: arm the relay"
            armed -> "Defend: disarm the relay"
            else -> "Defend: prevent arming"
        })
        facts.add("span", "chip clock" + if (armed) " armed" else "") {
            add("span", "chip-label", if (armed) "Fuse left" else "Round left")
            add("span", "chip-value", clock(s.clock))
        }
        facts.add("span", "chip us") {
            add("span", "chip-label", "You")
            add("span", "chip-value", s.us.size.toString())
        }
        facts.add("span", "chip them") {
            add("span", "chip-label", "Them")
            add("span", "chip-value", s.opponentsAlive.toString())
            if (s.opponentsUnlocated > 0) add("span", "chip-note", "${s.opponentsUnlocated} not located")
        }
        when (s.economy) {
            Economy.ECO -> facts.add("span", "chip warn", "Cheap loadouts")
            Economy.HALF -> facts.add("span", "chip warn", "Light loadouts")
            Economy.FULL -> Unit
        }
        s.tools.forEach { facts.add("span", "chip tool", it.name.lowercase().replaceFirstChar(Char::uppercase)) }
    }

    private fun HTMLElement.scoreView(label: String): ScoreView {
        lateinit var score: HTMLElement
        lateinit var multiplier: HTMLElement
        add("div", "hud-player") {
            add("span", "hud-label", label)
            score = add("span", "hud-score", "0")
            multiplier = add("span", "hud-multiplier", "×1")
        }
        return ScoreView(score, multiplier)
    }

    private fun HTMLElement.panel(player: Int, title: String, keys: List<String>): Panel {
        lateinit var fill: HTMLElement
        lateinit var verdict: HTMLElement
        val buttons = mutableListOf<HTMLButtonElement>()
        val texts = mutableListOf<HTMLElement>()
        val root = add("aside", "calls player-${player + 1}") {
            if (players == 2) setAttribute("aria-label", title)
            add("h2", "calls-title", title)
            add("div", "bar decision") { fill = add("div", "fill") }
            keys.forEachIndexed { slot, key ->
                buttons += button("call", onPress = { press(player, slot) }) {
                    add("kbd", text = key)
                    if (players == 2) {
                        setAttribute("aria-keyshortcuts", key)
                        add("span", "duel-row-number", (slot + 1).toString()) {
                            setAttribute("aria-hidden", "true")
                        }
                    }
                    texts += add("span", "call-text")
                    add("span", "call-mark")
                    disabled = true
                }
            }
            verdict = add("p", "verdict") { if (!demo) setAttribute("aria-live", "polite") }
        }
        return Panel(player, root, buttons, texts, fill, verdict, seat = title.takeIf { players == 2 }, interactive = !demo)
    }

    private class ScoreView(private val score: HTMLElement, private val multiplier: HTMLElement) {
        fun show(points: Int, next: Int) {
            score.textContent = points.grouped()
            multiplier.textContent = "×$next"
            multiplier.setAttribute("data-level", next.toString())
        }
    }

    /** The three calls of one player, their decision clock and the result line. */
    private class Panel(
        val player: Int,
        private val root: HTMLElement,
        private val buttons: List<HTMLButtonElement>,
        private val texts: List<HTMLElement>,
        private val fill: HTMLElement,
        private val verdict: HTMLElement,
        private val seat: String?,
        private val interactive: Boolean,
    ) {
        fun offer(calls: List<String>) {
            root.className = root.className.split(" ").filterNot { it.startsWith("is-") }.joinToString(" ")
            verdict.textContent = ""
            buttons.forEachIndexed { slot, button ->
                texts[slot].textContent = calls[slot]
                if (seat != null) button.setAttribute("aria-label", "$seat: ${calls[slot]}")
                button.className = "call"
                button.disabled = !interactive
            }
            time(100.0)
        }

        fun lock() {
            buttons.forEach { it.disabled = true }
            root.classList.add("is-locked")
            verdict.textContent = "Locked in"
        }

        fun verdict(bestSlot: Int, outcome: Outcome) {
            buttons.forEachIndexed { slot, button ->
                button.disabled = true
                if (slot == bestSlot) button.classList.add("is-best")
                if (slot == outcome.call?.slot && slot != bestSlot) button.classList.add("is-wrong")
                if (slot == outcome.call?.slot) button.classList.add("is-picked")
            }
            root.classList.remove("is-locked")
            root.classList.add(if (outcome.correct) "is-right" else "is-miss")
            verdict.textContent = when {
                outcome.correct && outcome.speedBonus -> "+${outcome.points.grouped()}"
                outcome.correct -> "+${outcome.points.grouped()}, no speed bonus"
                outcome.call == null -> "Too slow"
                else -> "Wrong call"
            }
        }

        fun available(canChoose: Boolean) {
            buttons.forEach { it.disabled = !interactive || !canChoose }
        }

        fun close() = available(false)

        fun time(share: Double) {
            fill.style.width = "${share.coerceIn(0.0, 100.0)}%"
        }
    }

    private companion object {
        const val COUNTDOWN_MS = 3_000L
        const val FINISH_PAUSE_MS = 1_400
        const val ENDING_SECONDS = 5
        const val HURRY_SECONDS = 10
        const val BOT_FASTEST_MS = 1_900L
        const val BOT_SLOWEST_MS = 3_400L
        const val BOT_ACCURACY = 0.8
        val LEFT_KEYS = listOf("1", "2", "3")
        val RIGHT_KEYS = listOf("8", "9", "0")
        val LEFT_CODES = listOf("Digit1", "Digit2", "Digit3")
        val RIGHT_CODES = listOf("Digit8", "Digit9", "Digit0")
        val NUMPAD_CODES = listOf("Numpad1", "Numpad2", "Numpad3")
    }
}
