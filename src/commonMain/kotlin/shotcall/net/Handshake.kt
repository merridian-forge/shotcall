package shotcall.net

/**
 * The part of a WebRTC session description that two phones must swap to open a data channel,
 * written short enough to fit in a QR code a phone camera reads from another phone's screen.
 *
 * Only a data channel is ever negotiated, so everything else in the description is the same on
 * every device and is written back by [toSdp]. No server sees any of it: it travels by camera.
 */
data class Handshake(
    /** Chosen by the phone that starts the duel, so an answer can only pair with its own offer. */
    val pairId: String,
    val setup: Setup,
    val ufrag: String,
    val pwd: String,
    /** The DTLS certificate's SHA-256 fingerprint: 32 bytes. */
    val fingerprint: ByteArray,
    val candidates: List<Candidate>,
) {
    enum class Setup(val code: Char, val sdp: String) { ACTPASS('x', "actpass"), ACTIVE('a', "active"), PASSIVE('p', "passive") }

    enum class Kind(val code: Char, val sdp: String, val priority: Long) {
        HOST('h', "host", 2122260223),
        SRFLX('s', "srflx", 1686052607),
    }

    data class Candidate(val kind: Kind, val address: String, val port: Int)

    fun encode(): String = listOf(
        VERSION, pairId, setup.code.toString(), ufrag, pwd, base64Url(fingerprint),
        candidates.joinToString(",") { "${it.kind.code}_${it.address}_${it.port}" },
    ).joinToString(SEP)

    fun toSdp(): String = buildString {
        fun line(text: String) = append(text).append("\r\n")
        line("v=0")
        line("o=- 1 2 IN IP4 127.0.0.1")
        line("s=-")
        line("t=0 0")
        line("a=group:BUNDLE 0")
        line("a=msid-semantic: WMS")
        line("m=application 9 UDP/DTLS/SCTP webrtc-datachannel")
        line("c=IN IP4 0.0.0.0")
        candidates.forEachIndexed { i, c ->
            val related = if (c.kind == Kind.SRFLX) " raddr 0.0.0.0 rport 0" else ""
            line("a=candidate:${i + 1} 1 udp ${c.kind.priority - i} ${c.address} ${c.port} typ ${c.kind.sdp}$related")
        }
        line("a=end-of-candidates")
        line("a=ice-ufrag:$ufrag")
        line("a=ice-pwd:$pwd")
        line("a=fingerprint:sha-256 " + fingerprint.joinToString(":") { (it.toInt() and 0xff).toString(16).padStart(2, '0').uppercase() })
        line("a=setup:${setup.sdp}")
        line("a=mid:0")
        line("a=sctp-port:5000")
        line("a=max-message-size:262144")
    }

    override fun equals(other: Any?): Boolean = other is Handshake && pairId == other.pairId && setup == other.setup &&
        ufrag == other.ufrag && pwd == other.pwd && fingerprint.contentEquals(other.fingerprint) && candidates == other.candidates

    override fun hashCode(): Int = encode().hashCode()

    companion object {
        private const val VERSION = "1"
        private const val SEP = "~"
        const val MAX_LENGTH = 900
        const val MAX_CANDIDATES = 6
        private val ICE = Regex("^[A-Za-z0-9+/]{4,256}$")
        private val PAIR = Regex("^[a-z0-9]{4,16}$")
        private val ADDRESS = Regex("^[0-9A-Za-z.:-]{3,64}$")

        /** Reads what the browser produced. Returns null when the description has no usable candidate. */
        fun fromSdp(sdp: String, pairId: String): Handshake? {
            val lines = sdp.lines().map { it.trim() }
            fun value(prefix: String) = lines.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)?.trim()
            val ufrag = value("a=ice-ufrag:") ?: return null
            val pwd = value("a=ice-pwd:") ?: return null
            val print = value("a=fingerprint:") ?: return null
            if (!print.lowercase().startsWith("sha-256 ")) return null
            val bytes = print.substringAfter(' ').split(':').map { it.toIntOrNull(16)?.toByte() ?: return null }.toByteArray()
            val setup = when (value("a=setup:")) {
                "actpass" -> Setup.ACTPASS
                "active" -> Setup.ACTIVE
                "passive" -> Setup.PASSIVE
                else -> return null
            }
            val candidates = lines.filter { it.startsWith("a=candidate:") }.mapNotNull(::candidate).distinct().take(MAX_CANDIDATES)
            if (candidates.isEmpty()) return null
            return Handshake(pairId, setup, ufrag, pwd, bytes, candidates).takeIf { it.valid() }
        }

        private fun candidate(line: String): Candidate? {
            val f = line.removePrefix("a=candidate:").split(' ')
            if (f.size < 8 || f[1] != "1" || !f[2].equals("udp", ignoreCase = true) || f[6] != "typ") return null
            val kind = Kind.entries.firstOrNull { it.sdp == f[7] } ?: return null
            val port = f[5].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return Candidate(kind, f[4], port)
        }

        /** Reads a scanned code. Returns null for anything that is not a complete, well-formed handshake. */
        fun decode(text: String): Handshake? {
            if (text.length > MAX_LENGTH) return null
            val f = text.split(SEP)
            if (f.size != 7 || f[0] != VERSION) return null
            val setup = Setup.entries.firstOrNull { f[2] == it.code.toString() } ?: return null
            val bytes = fromBase64Url(f[5]) ?: return null
            val candidates = f[6].split(',').map { part ->
                val c = part.split('_')
                if (c.size != 3) return null
                val kind = Kind.entries.firstOrNull { c[0] == it.code.toString() } ?: return null
                val port = c[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
                Candidate(kind, c[1], port)
            }
            return Handshake(f[1], setup, f[3], f[4], bytes, candidates).takeIf { it.valid() }
        }

        private fun Handshake.valid(): Boolean = PAIR.matches(pairId) && ICE.matches(ufrag) && ICE.matches(pwd) &&
            fingerprint.size == 32 && candidates.size in 1..MAX_CANDIDATES && candidates.all { ADDRESS.matches(it.address) }

        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        internal fun base64Url(bytes: ByteArray): String = buildString {
            var i = 0
            while (i < bytes.size) {
                val b0 = bytes[i].toInt() and 0xff
                val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xff else 0
                val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xff else 0
                append(ALPHABET[b0 shr 2])
                append(ALPHABET[((b0 and 3) shl 4) or (b1 shr 4)])
                if (i + 1 < bytes.size) append(ALPHABET[((b1 and 15) shl 2) or (b2 shr 6)])
                if (i + 2 < bytes.size) append(ALPHABET[b2 and 63])
                i += 3
            }
        }

        internal fun fromBase64Url(text: String): ByteArray? {
            if (text.length % 4 == 1) return null
            val out = ArrayList<Byte>()
            var buffer = 0
            var bits = 0
            for (ch in text) {
                val v = ALPHABET.indexOf(ch)
                if (v < 0) return null
                buffer = (buffer shl 6) or v
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out += ((buffer shr bits) and 0xff).toByte()
                }
            }
            return out.toByteArray()
        }
    }
}
