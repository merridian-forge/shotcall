package shotcall.ui

import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import shotcall.net.Handshake

/** Where pairing codes point, and how the answer code reaches the tab that is waiting for it. */
internal object Pairing {
    const val JOIN = "#j="
    const val ANSWER = "#a="
    const val START = "#phones"
    private const val KEY = "shotcall-pair-answer"
    private const val FRESH_MS = 10 * 60 * 1000.0

    fun base(): String = window.location.origin + window.location.pathname

    fun link(kind: String, hand: Handshake): String = base() + kind + hand.encode()

    fun newPairId(): String = (1..8).joinToString("") { "abcdefghijkmnpqrstuvwxyz23456789"[kotlin.random.Random.nextInt(32)].toString() }

    /** Reads a code from a pasted link or bare text. */
    fun read(text: String, kind: String): Handshake? = Handshake.decode(text.trim().substringAfter(kind, text.trim()))

    /** The camera opened the answer link in a new tab of this browser: hand it to the waiting tab. */
    fun relay(hand: Handshake) {
        val text = hand.encode()
        try { localStorage.setItem(KEY, "${js("Date.now()")}|$text") } catch (_: Throwable) { }
        try {
            val channel: dynamic = js("new BroadcastChannel('shotcall-pair-v1')")
            channel.postMessage(text)
            channel.close()
        } catch (_: Throwable) { }
    }

    /** Calls [found] with every answer for [pairId] that arrives, by broadcast, storage event or on return. */
    fun listen(pairId: String, found: (Handshake) -> Unit): () -> Unit {
        fun check(text: String?) {
            val hand = text?.let(Handshake::decode) ?: return
            if (hand.pairId == pairId) found(hand)
        }
        fun stored() {
            val raw = try { localStorage.getItem(KEY) } catch (_: Throwable) { null } ?: return
            val at = raw.substringBefore('|').toDoubleOrNull() ?: return
            if ((js("Date.now()") as Double) - at < FRESH_MS) check(raw.substringAfter('|'))
        }
        val channel: dynamic = try { js("new BroadcastChannel('shotcall-pair-v1')") } catch (_: Throwable) { null }
        channel?.onmessage = { event: dynamic -> check(event.data as? String) }
        val onStorage = { _: Event -> stored() }
        val onReturn = { _: Event -> stored() }
        window.addEventListener("storage", onStorage)
        window.addEventListener("focus", onReturn)
        window.document.addEventListener("visibilitychange", onReturn)
        val poll = window.setInterval({ stored() }, 1_000)
        return {
            try { channel?.close() } catch (_: Throwable) { }
            window.removeEventListener("storage", onStorage)
            window.removeEventListener("focus", onReturn)
            window.document.removeEventListener("visibilitychange", onReturn)
            window.clearInterval(poll)
        }
    }

    fun forget() {
        try { localStorage.removeItem(KEY) } catch (_: Throwable) { }
    }
}

/** Shared frame of the pairing screens: a heading, a code, what to do with it and a way back. */
private fun pairFrame(app: App, step: String, title: String, build: HTMLElement.() -> Unit): HTMLElement = el("main", "pair") {
    add("header", "pair-header") {
        add("p", "eyebrow", step)
        add("h1", "pair-title", title)
    }
    build()
    add("nav", "pair-actions") {
        button("ghost pair-cancel", onPress = app::leavePairing) {
            add("span", text = "Cancel")
            add("kbd", text = "Esc")
        }
    }
}

private fun HTMLElement.codeBlock(link: String, help: String): HTMLCanvasElement {
    lateinit var canvas: HTMLCanvasElement
    add("figure", "pair-code") {
        canvas = add("canvas", "pair-qr") {
            setAttribute("role", "img")
            setAttribute("aria-label", "Pairing code. $help")
        } as HTMLCanvasElement
        canvas.drawQr(link)
        // The same text the code carries, for tools and tests that cannot point a camera.
        canvas.setAttribute("data-link", link)
        add("figcaption", "pair-help", help)
    }
    add("div", "pair-share") {
        val share = window.navigator.asDynamic().share
        if (share != null) button("secondary pair-share-button", "Share link instead", onPress = {
            val data: dynamic = js("({})")
            data.title = "Shotcall duel"
            data.url = link
            try { window.navigator.asDynamic().share(data).catch { _: dynamic -> } } catch (_: Throwable) { }
        })
        button("ghost pair-copy", "Copy link", onPress = {
            try { window.navigator.asDynamic().clipboard.writeText(link).catch { _: dynamic -> } } catch (_: Throwable) { }
        })
    }
    return canvas
}

/** The first phone: shows its offer, then waits for the other phone's answer to come back by camera. */
internal class HostPairScreen(private val app: App) : Screen {
    private val pairId = Pairing.newPairId()
    private val link = PeerLink()
    private var stopListening: () -> Unit = {}
    private var handedOver = false
    private lateinit var body: HTMLElement
    private lateinit var status: HTMLElement

    override val element: HTMLElement = pairFrame(app, "Duel on two phones · Step 1 of 2", "Scan this with the other phone") {
        body = add("section", "pair-body")
        status = add("p", "pair-status", "Preparing a code…") {
            setAttribute("role", "status")
            setAttribute("aria-live", "polite")
        }
    }

    init {
        Pairing.forget()
        link.onOpen = {
            handedOver = true
            stopListening()
            app.playPhoneDuel(link, host = true)
        }
        link.onClose = { if (!handedOver) status.textContent = "The other phone could not be reached. Both phones need the same Wi-Fi or one phone's hotspot." }
        link.offer(pairId) { hand ->
            if (hand == null) {
                status.textContent = "This browser found no network route for a duel. Check Wi-Fi, then try again."
                return@offer
            }
            body.codeBlock(Pairing.link(Pairing.JOIN, hand), "Open the camera on the other phone and point it here. It opens Shotcall ready to join.")
            body.add("ol", "pair-next") {
                add("li", text = "The other phone then shows a code of its own.")
                add("li", text = "Scan that code with this phone's camera, then come back to this tab.")
            }
            body.add("label", "pair-paste") {
                add("span", text = "Or paste the other phone's link")
                val input = add("input", "pair-paste-input") as HTMLInputElement
                input.type = "url"
                input.setAttribute("autocomplete", "off")
                input.addEventListener("input", { Pairing.read(input.value, Pairing.ANSWER)?.let(::answered) })
            }
            status.textContent = "Waiting for the other phone."
            stopListening = Pairing.listen(pairId, ::answered)
        }
    }

    private fun answered(hand: Handshake) {
        if (hand.pairId != pairId || handedOver) return
        status.textContent = "Code received. Connecting…"
        link.accept(hand) { status.textContent = "That code does not belong to this duel. Scan the code the other phone shows now." }
    }

    override fun onKey(event: KeyboardEvent): Boolean = if (event.code == "Escape") true.also { app.leavePairing() } else false

    override fun dispose() {
        stopListening()
        if (!handedOver) link.close()
        Pairing.forget()
    }
}

/** The second phone, opened by the first phone's code: shows the answer for the first phone to scan. */
internal class GuestPairScreen(private val app: App, private val offer: Handshake?) : Screen {
    private val link = PeerLink()
    private var handedOver = false
    private lateinit var body: HTMLElement
    private lateinit var status: HTMLElement

    override val element: HTMLElement = pairFrame(app, "Duel on two phones · Step 2 of 2", "Let the first phone scan this") {
        body = add("section", "pair-body")
        status = add("p", "pair-status", "Reading the first phone's code…") {
            setAttribute("role", "status")
            setAttribute("aria-live", "polite")
        }
    }

    init {
        if (offer == null) {
            status.textContent = "This duel code is incomplete or from another version. Ask for a new one."
        } else {
            link.onOpen = {
                handedOver = true
                app.playPhoneDuel(link, host = false)
            }
            link.onClose = { if (!handedOver) status.textContent = "The first phone could not be reached. Both phones need the same Wi-Fi or one phone's hotspot." }
            link.answer(offer) { hand ->
                if (hand == null) {
                    status.textContent = "This browser found no network route for a duel. Check Wi-Fi, then scan again."
                    return@answer
                }
                body.codeBlock(Pairing.link(Pairing.ANSWER, hand), "On the first phone, open the camera and point it here, then go back to its Shotcall tab.")
                status.textContent = "Waiting for the first phone. The duel starts by itself."
            }
        }
    }

    override fun onKey(event: KeyboardEvent): Boolean = if (event.code == "Escape") true.also { app.leavePairing() } else false

    override fun dispose() {
        if (!handedOver) link.close()
    }
}

/** Opened by the camera on the first phone: passes the answer to the tab that is waiting for it. */
internal class AnswerRelayScreen(private val app: App, answer: Handshake?) : Screen {
    override val element: HTMLElement = el("main", "pair pair-relay") {
        add("header", "pair-header") {
            add("p", "eyebrow", "Duel on two phones")
            add("h1", "pair-title", if (answer != null) "Code received" else "Code not readable")
        }
        add("p", "pair-status", if (answer != null)
            "Go back to the Shotcall tab that showed the first code. The duel starts there in a moment. This tab can be closed."
        else
            "Scan the code again, or use Share link instead on the other phone.") {
            setAttribute("role", "status")
        }
        add("p", "pair-help", "The code only works in the same browser as the tab that is waiting for it.")
        add("nav", "pair-actions") { button("ghost", "Front page", onPress = app::showTitle) }
    }

    init {
        if (answer != null) Pairing.relay(answer)
    }
}
