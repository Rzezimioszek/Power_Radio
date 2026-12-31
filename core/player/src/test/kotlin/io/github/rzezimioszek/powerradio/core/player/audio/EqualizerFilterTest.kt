package io.github.rzezimioszek.powerradio.core.player.audio

import io.github.rzezimioszek.powerradio.core.model.Equalizer
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import io.github.rzezimioszek.powerradio.core.model.EqualizerPreset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class EqualizerFilterTest {

    private fun sine(hz: Int, rate: Int, amplitude: Float, frames: Int = rate) =
        FloatArray(frames * 2) { (amplitude * sin(2 * PI * hz * (it / 2) / rate)).toFloat() }

    /** Wzmocnienie w dB mierzone na drugiej połowie sygnału (po ustaleniu się filtru). */
    private fun gainAt(curve: EqualizerCurve?, hz: Int, rate: Int = 48_000, amplitude: Float = 0.05f): Double {
        val samples = sine(hz, rate, amplitude)
        val before = rms(samples)
        EqualizerFilter(rate, 2).apply { target = curve; reset() }.process(samples, rate)
        return 20 * log10(rms(samples) / before)
    }

    private fun rms(x: FloatArray): Double {
        val half = x.drop(x.size / 2)
        return sqrt(half.sumOf { it.toDouble() * it } / half.size)
    }

    @Test
    fun `suwak podbija swoje pasmo o ustawiona wartosc`() {
        Equalizer.Bands.forEachIndexed { band, hz ->
            val curve = EqualizerPreset.Flat.curve.withGain(band, 6f)
            assertEquals("$hz Hz", 6.0, gainAt(curve, hz), 0.1)
        }
        // Dwie oktawy dalej prawie nic się nie zmienia.
        assertEquals(0.0, gainAt(EqualizerPreset.Flat.curve.withGain(5, 6f), 250), 0.6)
        assertEquals(-5.0, gainAt(EqualizerPreset.Flat.curve.copy(preamp = -5f), 1_000), 0.05)
    }

    @Test
    fun `wylaczony i plaski nie zmieniaja dzwieku`() {
        listOf(null, EqualizerPreset.Flat.curve).forEach { curve ->
            val samples = sine(440, 44_100, 0.9f)
            val original = samples.copyOf()
            EqualizerFilter(44_100, 2).apply { target = curve; reset() }.process(samples, 44_100)
            assertArrayEquals(original, samples, 0f)
        }
    }

    @Test
    fun `maksymalne podbicie glosnego dzwieku nie przesterowuje`() {
        val curve = EqualizerCurve(List(10) { 12f }, preamp = 12f)
        val samples = sine(1_000, 48_000, 1f)
        EqualizerFilter(48_000, 2).apply { target = curve; reset() }.process(samples, 48_000)
        assertTrue(samples.all { it.isFinite() && abs(it) <= 0.981f })
    }

    @Test
    fun `zmiana krzywej w trakcie nie robi skoku`() {
        val samples = sine(100, 48_000, 0.3f)
        val filter = EqualizerFilter(48_000, 2).apply { reset() }
        filter.target = EqualizerPreset.Bass.curve
        filter.process(samples, 48_000)
        val jump = (2 until samples.size).maxOf { abs(samples[it] - samples[it - 2]) }
        assertTrue("skok $jump", jump < 0.02f)
    }

    @Test
    fun `niska czestotliwosc probkowania pomija najwyzsze pasma`() {
        val gain = gainAt(EqualizerCurve(List(10) { 12f }), 1_000, rate = 22_050)
        assertTrue(gain.isFinite())
    }
}
