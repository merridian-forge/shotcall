package shotcall.net

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandshakeTest {
    // The shape Chrome produces for a data channel offer once gathering completes (values made up).
    private val offer = listOf(
        "v=0", "o=- 4611731400430051336 2 IN IP4 127.0.0.1", "s=-", "t=0 0", "a=group:BUNDLE 0",
        "a=extmap-allow-mixed", "a=msid-semantic: WMS",
        "m=application 50219 UDP/DTLS/SCTP webrtc-datachannel", "c=IN IP4 192.0.2.10",
        "a=candidate:3015240513 1 udp 2113937151 0f5c1d2e-3a4b-4c5d-8e9f-a0b1c2d3e4f5.local 50219 typ host generation 0 network-cost 999",
        "a=candidate:842163049 1 udp 1677729535 203.0.113.7 50219 typ srflx raddr 0.0.0.0 rport 0 generation 0 network-cost 999",
        "a=candidate:4233069003 1 tcp 1518280447 192.0.2.10 9 typ host tcptype active generation 0",
        "a=ice-ufrag:Yq4u", "a=ice-pwd:mS1PmKcDWjx6rS/Lh1c9dT2V", "a=ice-options:trickle",
        "a=fingerprint:sha-256 7B:8A:2F:11:00:FE:9C:3D:4E:5F:60:71:82:93:A4:B5:C6:D7:E8:F9:0A:1B:2C:3D:4E:5F:60:71:82:93:A4:B5",
        "a=setup:actpass", "a=mid:0", "a=sctp-port:5000", "a=max-message-size:262144",
    ).joinToString("\r\n") + "\r\n"

    @Test
    fun anOfferSurvivesTheTripThroughAQrCode() {
        val hand = assertNotNull(Handshake.fromSdp(offer, "k3p9q2"))
        assertEquals(2, hand.candidates.size, "the TCP candidate is left out")
        val text = hand.encode()
        assertTrue(text.length < 200, "short enough for a phone camera: ${text.length} chars")
        assertEquals(hand, Handshake.decode(text))
    }

    @Test
    fun theRebuiltDescriptionCarriesEveryFieldTheOtherPhoneChecks() {
        val sdp = Handshake.decode(Handshake.fromSdp(offer, "k3p9q2")!!.encode())!!.toSdp()
        listOf(
            "a=ice-ufrag:Yq4u", "a=ice-pwd:mS1PmKcDWjx6rS/Lh1c9dT2V", "a=setup:actpass", "a=mid:0",
            "a=fingerprint:sha-256 7B:8A:2F:11:00:FE:9C:3D:4E:5F:60:71:82:93:A4:B5:C6:D7:E8:F9:0A:1B:2C:3D:4E:5F:60:71:82:93:A4:B5",
            "0f5c1d2e-3a4b-4c5d-8e9f-a0b1c2d3e4f5.local 50219 typ host", "203.0.113.7 50219 typ srflx",
            "m=application 9 UDP/DTLS/SCTP webrtc-datachannel",
        ).forEach { assertTrue(it in sdp, it) }
        assertTrue(sdp.endsWith("\r\n"))
    }

    @Test
    fun base64RoundTripsEveryLength() {
        for (n in 0..40) {
            val bytes = ByteArray(n) { (it * 37 + n).toByte() }
            assertContentEquals(bytes, Handshake.fromBase64Url(Handshake.base64Url(bytes)))
        }
    }

    @Test
    fun brokenOrForeignCodesAreRefused() {
        val good = Handshake.fromSdp(offer, "k3p9q2")!!.encode()
        listOf(
            "", "hello", good.replaceFirst("1~", "2~"), good.substringBeforeLast('~'), good + "~x",
            good.replace("k3p9q2", "BAD ID"), good.replace("_50219", "_0"), "1~" + "x".repeat(950),
        ).forEach { assertNull(Handshake.decode(it), it) }
        assertNull(Handshake.fromSdp(offer.lines().filterNot { it.startsWith("a=candidate") }.joinToString("\r\n"), "k3p9q2"), "no candidate")
        assertNull(Handshake.fromSdp(offer.replace("sha-256", "sha-1"), "k3p9q2"))
    }
}
