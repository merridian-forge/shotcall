package shotcall.ui

import kotlinx.browser.window
import shotcall.net.Handshake

/**
 * One WebRTC data channel between two browsers, with no server in between: the two descriptions are
 * carried by QR codes read with the phones' own cameras. A public STUN address is offered so phones on
 * different networks can still find each other; on one Wi-Fi or a phone hotspot none is needed.
 */
class PeerLink {
    private val connection: dynamic = js("new RTCPeerConnection({ iceServers: [{ urls: 'stun:stun.l.google.com:19302' }] })")
    private var channel: dynamic = null
    private var closed = false

    var onOpen: () -> Unit = {}
    var onMessage: (String) -> Unit = {}
    var onClose: () -> Unit = {}

    val open: Boolean get() = channel != null && channel.readyState == "open"

    /** Starts a duel: returns the offer to show as a code, or null when the browser found no route. */
    fun offer(pairId: String, done: (Handshake?) -> Unit) {
        wire(connection.createDataChannel("shotcall-duel", js("({ ordered: true })")))
        connection.createOffer()
            .then { description: dynamic -> connection.setLocalDescription(description) }
            .then { _: dynamic -> gathered { done(Handshake.fromSdp(connection.localDescription.sdp as String, pairId)) } }
            .catch { _: dynamic -> done(null) }
    }

    /** Joins a duel from a scanned offer: returns the answer to show back, or null. */
    fun answer(offer: Handshake, done: (Handshake?) -> Unit) {
        connection.ondatachannel = { event: dynamic -> wire(event.channel) }
        connection.setRemoteDescription(description("offer", offer.toSdp()))
            .then { _: dynamic -> connection.createAnswer() }
            .then { description: dynamic -> connection.setLocalDescription(description) }
            .then { _: dynamic -> gathered { done(Handshake.fromSdp(connection.localDescription.sdp as String, offer.pairId)) } }
            .catch { _: dynamic -> done(null) }
    }

    /** Completes the duel the host started. [failed] runs when the answer does not fit the offer. */
    fun accept(answer: Handshake, failed: () -> Unit) {
        // The answer can arrive twice at once (broadcast and storage): only the first one is applied.
        if (answering || connection.remoteDescription != null) return
        answering = true
        connection.setRemoteDescription(description("answer", answer.toSdp())).catch { _: dynamic -> answering = false; failed() }
    }
    private var answering = false

    fun send(text: String) {
        if (open) try { channel.send(text) } catch (_: Throwable) { }
    }

    fun close() {
        if (closed) return
        closed = true
        try { channel?.close() } catch (_: Throwable) { }
        try { connection.close() } catch (_: Throwable) { }
    }

    private fun wire(next: dynamic) {
        channel = next
        next.onopen = { _: dynamic -> if (!closed) onOpen() }
        next.onmessage = { event: dynamic -> if (!closed && event.data is String) onMessage(event.data as String) }
        next.onclose = { _: dynamic -> if (!closed) { closed = true; onClose() } }
        connection.onconnectionstatechange = { _: dynamic ->
            if (!closed && connection.connectionState == "failed") { closed = true; onClose() }
        }
    }

    /** Waits until the browser has listed its routes, or [GATHER_MS] at most (a STUN server may be out of reach). */
    private fun gathered(then: () -> Unit) {
        var done = false
        fun finish() { if (!done) { done = true; then() } }
        if (connection.iceGatheringState == "complete") return finish()
        connection.onicegatheringstatechange = { _: dynamic -> if (connection.iceGatheringState == "complete") finish() }
        window.setTimeout({ finish() }, GATHER_MS)
    }

    private fun description(type: String, sdp: String): dynamic {
        val d: dynamic = js("({})")
        d.type = type
        d.sdp = sdp
        return d
    }

    companion object {
        const val GATHER_MS = 2_500
        val supported: Boolean get() = js("typeof RTCPeerConnection !== 'undefined'") as Boolean
    }
}
