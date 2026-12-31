package io.github.rzezimioszek.powerradio.core.player.audio

import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Podgląd granego dźwięku dla wizualizacji, bez mikrofonu i bez uprawnień.
 *
 * Próbki trafiają tu, zanim będzie je słychać (bufor systemu, a przy Bluetooth jeszcze opóźnienie
 * słuchawek), dlatego każda porcja ma czas odtwarzania, a [read] oddaje te z bieżącej pozycji.
 * Pisze wątek odtwarzania, czyta wątek rysujący; rzadki wyścig psuje najwyżej jedną klatkę obrazu.
 */
@Singleton
class AudioTap internal constructor(private val nanoTime: () -> Long) : WaveformSource {

    @Inject constructor() : this(System::nanoTime)

    /** Ramka [frame] (licząc od początku) ma czas odtwarzania [timeUs]. */
    private class Anchor(val frame: Long, val timeUs: Long, val sampleRate: Int)

    private class Position(val timeUs: Long, val atNanos: Long, val playing: Boolean)

    private val ring = FloatArray(CAPACITY)
    @Volatile private var written = 0L
    @Volatile private var anchor: Anchor? = null
    @Volatile private var position: Position? = null
    @Volatile private var lastRead = nanoTime() - IDLE_NANOS

    /** Gdy nikt nie rysuje, nie ma po co zapisywać próbek (ekran zwykle jest zgaszony). */
    internal val isWatched: Boolean get() = nanoTime() - lastRead < IDLE_NANOS

    internal fun write(samples: FloatArray, frames: Int, channels: Int, timeUs: Long, sampleRate: Int) {
        val first = written
        anchor = Anchor(first, timeUs, sampleRate)
        for (frame in 0 until frames) {
            var sum = 0f
            for (i in frame * channels until (frame + 1) * channels) sum += samples[i]
            ring[((first + frame) and MASK).toInt()] = sum / channels
        }
        written = first + frames
    }

    internal fun onPosition(timeUs: Long, playing: Boolean) {
        position = Position(timeUs, nanoTime(), playing)
    }

    /** Pauza: nic nie słychać, ale zapisane próbki przydadzą się po wznowieniu. */
    internal fun clearPosition() {
        position = null
    }

    internal fun clear() {
        anchor = null
        position = null
    }

    override fun read(out: FloatArray): Int {
        val now = nanoTime()
        lastRead = now
        val anchor = anchor
        val position = position
        if (anchor == null || position == null || !position.playing) return silence(out)
        // Pozycję dostajemy co kilkanaście ms; między odczytami dolicza ją zegar.
        val elapsedUs = ((now - position.atNanos) / 1_000).coerceIn(0, MAX_EXTRAPOLATION_US)
        val end = anchor.frame + (position.timeUs + elapsedUs - anchor.timeUs) * anchor.sampleRate / 1_000_000
        val available = written
        val oldest = maxOf(0, available - CAPACITY)
        if (end <= oldest || end > available + anchor.sampleRate) return silence(out)
        for (i in out.indices) {
            val frame = end - out.size + i
            out[i] = if (frame in oldest until available) ring[(frame and MASK).toInt()] else 0f
        }
        return anchor.sampleRate
    }

    private fun silence(out: FloatArray): Int {
        out.fill(0f)
        return 0
    }

    private companion object {
        const val CAPACITY = 1 shl 18 // ok. 5 s przy 48 kHz — z zapasem na bufor i Bluetooth
        const val MASK = (CAPACITY - 1).toLong()
        const val IDLE_NANOS = 2_000_000_000L
        const val MAX_EXTRAPOLATION_US = 300_000L
    }
}
