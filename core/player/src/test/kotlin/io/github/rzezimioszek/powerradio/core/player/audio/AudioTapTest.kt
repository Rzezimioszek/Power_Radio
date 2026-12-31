package io.github.rzezimioszek.powerradio.core.player.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTapTest {
    private var now = 10_000_000_000L
    private val tap = AudioTap { now }

    /** Sekunda dźwięku 1000 Hz, w której próbka = numer ramki; czas startu 5 s. */
    private fun writeRamp() = tap.write(FloatArray(2_000) { (it / 2).toFloat() }, 1_000, 2, 5_000_000, 1_000)

    @Test
    fun `oddaje probki z pozycji ktora slychac, a nie najnowsze`() {
        writeRamp()
        tap.onPosition(5_500_000, playing = true)
        val out = FloatArray(4)
        assertEquals(1_000, tap.read(out))
        assertArrayEquals(floatArrayOf(496f, 497f, 498f, 499f), out, 0f)
        now += 100_000_000
        tap.read(out)
        assertArrayEquals(floatArrayOf(596f, 597f, 598f, 599f), out, 0f)
    }

    @Test
    fun `cisza po pauzie i przed startem`() {
        val out = FloatArray(4) { 1f }
        assertEquals(0, tap.read(out))
        assertArrayEquals(FloatArray(4), out, 0f)
        writeRamp()
        tap.onPosition(5_500_000, playing = true)
        tap.clearPosition()
        assertEquals(0, tap.read(out))
    }

    @Test
    fun `zbiera probki tylko gdy ktos patrzy`() {
        assertFalse(tap.isWatched)
        tap.read(FloatArray(4))
        assertTrue(tap.isWatched)
        now += 3_000_000_000
        assertFalse(tap.isWatched)
    }
}
