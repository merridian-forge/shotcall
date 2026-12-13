package shotcall.ui

import kotlinx.browser.window
import kotlinx.browser.document

/** Short synthesised cues and a quiet run loop. Nothing is loaded from the network and nothing plays before the first input. */
class Sound(private val isMuted: () -> Boolean, private val musicEnabled: () -> Boolean) {
    private var musicBus: dynamic = null
    private var context: dynamic = null
    private var music: Int? = null
    private var nextStep = 0.0
    private var step = 0
    private var urgent = false

    /** Browsers only allow audio after a user gesture; call this from one. */
    fun unlock() {
        if (context != null) {
            if (context.state == "suspended" || context.state == "interrupted") {
                try { context.resume().catch { _: dynamic -> null } } catch (_: Throwable) {}
            }
            return
        }
        val constructor: dynamic = js("window.AudioContext || window.webkitAudioContext")
        if (constructor != null) {
            context = try {
                js("new constructor()")
            } catch (_: Throwable) {
                null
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

    fun tick(): Unit = tone(880.0, 0.0, 0.04, "square", 0.05)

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

    /**
     * Starts the loop that runs under a run: a bass line on the beat and a soft arpeggio, at 120 beats a minute.
     * Steps are scheduled a little ahead on the audio clock, so a slow frame never makes the music stumble.
     */
    fun startMusic() {
        stopMusic()
        val audio = context ?: return
        if (!musicEnabled() || isMuted() || document.asDynamic().hidden == true || audio.state != "running") return
        try {
            val bus = audio.createGain()
            bus.gain.value = MUSIC_LEVEL
            bus.connect(audio.destination)
            musicBus = bus
        } catch (_: Throwable) {
            return
        }
        urgent = false
        step = 0
        nextStep = (audio.currentTime as Double) + 0.05
        music = window.setInterval({ schedule() }, SCHEDULE_MS)
    }

    /** Keep the bed quieter and sparser in the last seconds of a run. */
    fun hurry(on: Boolean) {
        urgent = on
    }

    fun stopMusic() {
        music?.let(window::clearInterval)
        music = null
        try { musicBus?.disconnect() } catch (_: Throwable) {}
        musicBus = null
    }

    private fun schedule() {
        val audio = context ?: return stopMusic()
        val bus = musicBus ?: return stopMusic()
        if (!musicEnabled() || isMuted() || document.asDynamic().hidden == true || audio.state != "running") return stopMusic()
        val now = audio.currentTime as Double
        if (nextStep < now) nextStep = now + 0.02
        while (nextStep < now + LOOKAHEAD_S) {
            val delay = nextStep - now
            val bar = (step / 8) % BASS.size
            val root = BASS[bar]
            if (step % 4 == 0) tone(root, delay, 0.22, "triangle", if (urgent) 0.026 else 0.07, bus)
            if (!urgent && step % 4 == 2) tone(root * 2, delay, 0.08, "triangle", 0.035, bus)
            if (!urgent && step % 2 == 0) {
                val ratio = ARPEGGIO[step % ARPEGGIO.size].let { if (it == MINOR_THIRD && bar != 0) MAJOR_THIRD else it }
                val note = root * 4 * ratio
                tone(note, delay, 0.07, "sine", 0.022, bus)
            }
            step++
            nextStep += STEP_S
        }
    }

    private fun tone(frequency: Double, delay: Double, duration: Double, shape: String, volume: Double, destination: dynamic = null) {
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
            gain.connect(destination ?: audio.destination)
            oscillator.start(start)
            oscillator.stop(start + duration + 0.02)
        } catch (_: Throwable) {
            // A sound that cannot play must never stop the game.
        }
    }

    private companion object {
        // Preserve the character of the source-written loop without masking foreground cues.
        const val MUSIC_LEVEL = 0.38
        const val SCHEDULE_MS = 50
        const val LOOKAHEAD_S = 0.2

        /** An eighth note at 120 beats a minute. */
        const val STEP_S = 0.25

        /** A minor, F, C, G: one bar each. */
        val BASS = doubleArrayOf(55.0, 43.65, 65.41, 49.0)

        const val MINOR_THIRD = 1.1892
        const val MAJOR_THIRD = 1.2599

        /** Root, third, fifth, octave, as frequency ratios; the third is major on every chord but A minor. */
        val ARPEGGIO = doubleArrayOf(1.0, MINOR_THIRD, 1.4983, 2.0, 1.4983, MINOR_THIRD)
    }
}
