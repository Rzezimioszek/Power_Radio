package io.github.rzezimioszek.powerradio.core.ui.visual

import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumAnalyzerTest {
    private var hz = 1_000
    private var rate = 48_000
    private val analyzer = SpectrumAnalyzer(
        WaveformSource { out ->
            for (i in out.indices) out[i] = if (rate == 0) 0f else (0.3 * sin(2 * PI * hz * i / rate)).toFloat()
            rate
        },
    )

    private fun loudestBar(hz: Int): Int {
        this.hz = hz
        repeat(100) { analyzer.update(0.1f) }
        return analyzer.bars.indices.maxBy { analyzer.bars[it] }
    }

    @Test
    fun `wyzszy ton podnosi slupek dalej w prawo`() {
        val bars = listOf(60, 250, 1_000, 4_000, 14_000).map(::loudestBar)
        assertEquals(bars.sorted().distinct(), bars)
        assertTrue(bars.first() <= 2 && bars.last() >= 21)
    }

    @Test
    fun `w ciszy slupki i szczyty opadaja do zera`() {
        loudestBar(1_000)
        rate = 0
        val before = analyzer.bars.max()
        assertTrue(analyzer.update(0.016f))
        assertTrue(analyzer.bars.max() > before * 0.9f) // opada stopniowo
        assertTrue(analyzer.peaks.max() >= analyzer.bars.max())
        repeat(200) { analyzer.update(0.016f) }
        assertFalse(analyzer.update(0.016f))
        assertEquals(0f, analyzer.peaks.max(), 0f)
    }
}
