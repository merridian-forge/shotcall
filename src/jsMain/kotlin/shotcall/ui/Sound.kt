package shotcall.ui

/** Short synthesised cues. Nothing is loaded from the network and nothing plays before the first input. */
class Sound(private val isMuted: () -> Boolean) {
    private var context: dynamic = null

    /** Browsers only allow audio after a user gesture; call this from one. */
    fun unlock() {
        if (context != null) {
            if (context.state == "suspended") context.resume()
            return
        }
        val constructor: dynamic = js("window.AudioContext || window.webkitAudioContext")
        if (constructor != null) {
            try {
                context = js("new constructor()")
            } catch (_: Throwable) {
                context = null
            }
        }
    }

    fun right(multiplier: Int) {
        val base = 520.0 + 60.0 * (multiplier - 1)
        tone(base, 0.0, 0.09, "triangle", 0.16)
        tone(base * 1.5, 0.08, 0.14, "triangle", 0.16)
    }

    fun wrong() {
        tone(170.0, 0.0, 0.22, "sawtooth", 0.10)
        tone(120.0, 0.10, 0.24, "sawtooth", 0.10)
    }

    fun tick() = tone(880.0, 0.0, 0.04, "square", 0.05)

    fun start() {
        tone(392.0, 0.0, 0.10, "triangle", 0.14)
        tone(523.0, 0.10, 0.10, "triangle", 0.14)
        tone(784.0, 0.20, 0.18, "triangle", 0.14)
    }

    fun finish() {
        tone(784.0, 0.0, 0.14, "triangle", 0.14)
        tone(587.0, 0.14, 0.14, "triangle", 0.14)
        tone(392.0, 0.28, 0.30, "triangle", 0.14)
    }

    private fun tone(frequency: Double, delay: Double, duration: Double, shape: String, volume: Double) {
        val audio = context ?: return
        if (isMuted()) return
        try {
            val start = (audio.currentTime as Double) + delay
            val oscillator = audio.createOscillator()
            val gain = audio.createGain()
            oscillator.type = shape
            oscillator.frequency.value = frequency
            gain.gain.setValueAtTime(volume, start)
            gain.gain.exponentialRampToValueAtTime(0.0001, start + duration)
            oscillator.connect(gain)
            gain.connect(audio.destination)
            oscillator.start(start)
            oscillator.stop(start + duration + 0.02)
        } catch (_: Throwable) {
            // A sound that cannot play must never stop the game.
        }
    }
}
