package io.github.rzezimioszek.powerradio.screen

import io.github.rzezimioszek.powerradio.core.ui.visual.VisualMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSettingsTest {

    private val default = ScreenSettings(IdleAction.Off, 5)

    @Test
    fun `logo wylacza okladki a okladka je wlacza`() {
        val logo = default.withVisual(VisualMode.Logo)
        assertFalse(logo.showCovers)
        assertTrue(logo.withVisual(VisualMode.Cover).showCovers)
    }

    @Test
    fun `slupki i fala nie zmieniaja okladek`() {
        val bars = default.withVisual(VisualMode.Logo).withVisual(VisualMode.Bars)
        assertFalse(bars.showCovers)
        assertTrue(default.withVisual(VisualMode.Scope).showCovers)
    }

    @Test
    fun `przelacznik w ustawieniach zmienia obraz tylko bez wizualizacji`() {
        assertEquals(VisualMode.Logo, default.withCovers(false).visual)
        assertEquals(VisualMode.Bars, default.withVisual(VisualMode.Bars).withCovers(false).visual)
    }

    @Test
    fun `dotykanie grafiki wraca do wybranego obrazu`() {
        for (start in listOf(default, default.withVisual(VisualMode.Logo))) {
            var settings = start
            repeat(3) { settings = settings.withVisual(settings.visual.next(settings.still)) }
            assertEquals(start, settings)
        }
    }
}
