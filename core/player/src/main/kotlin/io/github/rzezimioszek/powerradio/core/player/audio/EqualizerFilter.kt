package io.github.rzezimioszek.powerradio.core.player.audio

import io.github.rzezimioszek.powerradio.core.model.Equalizer
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Korektor 10-pasmowy: filtry szczytowe (biquad) jeden za drugim, przedwzmocnienie
 * i ogranicznik, dzięki któremu podbite pasma nie przesterowują dźwięku.
 *
 * Używany tylko z wątku odtwarzania; [target] można zmieniać skądkolwiek. Do nowej krzywej
 * dochodzi stopniowo, więc zmiana suwaka nie trzeszczy.
 */
internal class EqualizerFilter(private val sampleRate: Int, private val channels: Int) {

    /** null = korektor wyłączony. */
    @Volatile var target: EqualizerCurve? = null

    private val bands = Equalizer.Bands.size
    private val gains = FloatArray(bands)
    private var preamp = 0f

    // Współczynniki pasm: b0, b1, b2, a1, a2 (znormalizowane przez a0).
    private val coefficients = DoubleArray(bands * 5)
    private val state = DoubleArray(bands * channels * 2)
    private var limiterGain = 1.0
    private val limiterRelease = 1 - exp(-1.0 / (LIMITER_RELEASE_S * sampleRate))

    /** Od razu ustawia docelową krzywą — nowy strumień nie ma czego wygładzać. */
    fun reset() {
        state.fill(0.0)
        limiterGain = 1.0
        val curve = target
        for (band in 0 until bands) {
            gains[band] = curve?.gains?.get(band) ?: 0f
            updateBand(band)
        }
        preamp = curve?.preamp ?: 0f
    }

    /** Przetwarza w miejscu [frames] ramek z przeplotem kanałów, próbki w zakresie −1…1. */
    fun process(samples: FloatArray, frames: Int) {
        var start = 0
        while (start < frames) {
            val end = minOf(start + BLOCK, frames)
            approachTarget()
            if (!isNeutral()) processBlock(samples, start, end)
            start = end
        }
    }

    /** Czy filtr zmienia dźwięk (także gdy po wyłączeniu dopiero wraca do zera). */
    val isActive: Boolean get() = target != null || !isNeutral()

    private fun isNeutral() = preamp == 0f && limiterGain > 0.9999 && gains.all { it == 0f }

    private fun approachTarget() {
        val curve = target
        for (band in 0 until bands) {
            val goal = curve?.gains?.get(band) ?: 0f
            if (gains[band] != goal) {
                gains[band] = step(gains[band], goal)
                updateBand(band)
                // Pasmo o zerowym wzmocnieniu jest pomijane; przy powrocie ma zacząć od ciszy.
                if (gains[band] == 0f) state.fill(0.0, band * channels * 2, (band + 1) * channels * 2)
            }
        }
        preamp = step(preamp, curve?.preamp ?: 0f)
    }

    private fun step(from: Float, to: Float) = if (abs(to - from) <= STEP_DB) to else from + if (to > from) STEP_DB else -STEP_DB

    private fun processBlock(samples: FloatArray, start: Int, end: Int) {
        val amplify = 10.0.pow(preamp / 20.0)
        for (band in 0 until bands) {
            if (gains[band] == 0f) continue
            val c = band * 5
            val b0 = coefficients[c]
            val b1 = coefficients[c + 1]
            val b2 = coefficients[c + 2]
            val a1 = coefficients[c + 3]
            val a2 = coefficients[c + 4]
            for (channel in 0 until channels) {
                val s = (band * channels + channel) * 2
                var z1 = state[s]
                var z2 = state[s + 1]
                var i = start * channels + channel
                val last = end * channels
                while (i < last) {
                    val x = samples[i].toDouble()
                    val y = b0 * x + z1
                    z1 = b1 * x - a1 * y + z2
                    z2 = b2 * x - a2 * y
                    samples[i] = y.toFloat()
                    i += channels
                }
                // Liczby zdenormalizowane w ciszy potrafią spowolnić procesor.
                state[s] = if (abs(z1) < 1e-20) 0.0 else z1
                state[s + 1] = if (abs(z2) < 1e-20) 0.0 else z2
            }
        }
        for (frame in start until end) {
            val first = frame * channels
            var peak = 0.0
            for (i in first until first + channels) peak = maxOf(peak, abs(samples[i] * amplify))
            limiterGain += (1 - limiterGain) * limiterRelease
            if (peak * limiterGain > CEILING) limiterGain = CEILING / peak
            val gain = (amplify * limiterGain).toFloat()
            for (i in first until first + channels) samples[i] *= gain
        }
    }

    /** Filtr szczytowy wg „Audio EQ Cookbook” Roberta Bristow-Johnsona. */
    private fun updateBand(band: Int) {
        val c = band * 5
        val hz = Equalizer.Bands[band]
        if (hz >= sampleRate * 0.45) { // strumień 22 kHz nie ma pasma 16 kHz
            coefficients.fill(0.0, c, c + 5)
            coefficients[c] = 1.0
            return
        }
        val a = 10.0.pow(gains[band] / 40.0)
        val w = 2 * PI * hz / sampleRate
        val alpha = sin(w) / (2 * Q)
        val a0 = 1 + alpha / a
        coefficients[c] = (1 + alpha * a) / a0
        coefficients[c + 1] = -2 * cos(w) / a0
        coefficients[c + 2] = (1 - alpha * a) / a0
        coefficients[c + 3] = -2 * cos(w) / a0
        coefficients[c + 4] = (1 - alpha / a) / a0
    }

    private companion object {
        const val BLOCK = 128
        const val STEP_DB = 0.25f
        const val Q = 1.41 // szerokość jednej oktawy
        const val CEILING = 0.98
        const val LIMITER_RELEASE_S = 0.15
    }
}
