package io.github.rzezimioszek.powerradio.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EqualizerTest {
    @Test
    fun `zapis i odczyt daja te sama krzywa`() {
        EqualizerPreset.entries.forEach { assertEquals(it.curve, EqualizerCurve.decode(it.curve.encode())) }
        val curve = EqualizerPreset.Rock.curve.withGain(3, 2.5f).copy(preamp = -4f)
        assertEquals(curve, EqualizerCurve.decode(curve.encode()))
    }

    @Test
    fun `uszkodzony zapis jest pomijany`() {
        listOf(null, "", "1,2", "a,b", List(11) { "NaN" }.joinToString(",")).forEach { assertNull(EqualizerCurve.decode(it)) }
    }

    @Test
    fun `zmiana suwaka daje ustawienie wlasne`() {
        assertEquals(EqualizerPreset.Rock, EqualizerState(shared = EqualizerPreset.Rock.curve).preset)
        assertNull(EqualizerState(shared = EqualizerPreset.Rock.curve.withGain(0, 1f)).preset)
    }

    @Test
    fun `ustawienie stacji nie rusza wspolnego`() {
        val shared = EqualizerState().withCurve(EqualizerPreset.Rock.curve)
        val own = shared.withStationOnly(true).withCurve(EqualizerPreset.Speech.curve)
        assertEquals(EqualizerPreset.Speech, own.preset)
        assertEquals(EqualizerPreset.Rock.curve, own.shared)
        assertEquals(shared, own.withStationOnly(false))
    }
}
