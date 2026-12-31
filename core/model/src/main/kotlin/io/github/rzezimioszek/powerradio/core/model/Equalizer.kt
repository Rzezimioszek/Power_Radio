package io.github.rzezimioszek.powerradio.core.model

import kotlinx.serialization.Serializable

/** Krzywa korektora: wzmocnienie pasm [Equalizer.Bands] i przedwzmocnienie, w decybelach. */
@Serializable
data class EqualizerCurve(
    val gains: List<Float>,
    val preamp: Float = 0f,
) {
    init {
        require(gains.size == Equalizer.Bands.size)
    }

    fun withGain(band: Int, gain: Float) = copy(gains = gains.toMutableList().also { it[band] = Equalizer.coerce(gain) })

    /** Postać do zapisu w ustawieniach: przedwzmocnienie, a po nim pasma. */
    fun encode(): String = (listOf(preamp) + gains).joinToString(",")

    companion object {
        /** null, gdy zapis jest uszkodzony albo ma inną liczbę pasm. */
        fun decode(text: String?): EqualizerCurve? {
            val values = text?.split(',')?.map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null } ?: return null
            if (values.size != Equalizer.Bands.size + 1) return null
            return EqualizerCurve(values.drop(1).map(Equalizer::coerce), Equalizer.coerce(values[0]))
        }
    }
}

enum class EqualizerPreset(val label: String, vararg gains: Float) {
    Flat("Płaski", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    Rock("Rock", 5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4f),
    Dance("Dance", 6f, 5.5f, 3f, 0f, -1f, -2f, 0f, 2f, 3f, 3f),
    Pop("Pop", -1f, 1f, 2f, 3f, 3f, 2f, 1f, 1f, 1.5f, 1.5f),
    Classical("Klasyka", 2f, 2f, 1f, 0f, 0f, 0f, 0f, 1f, 2f, 3f),
    Bass("Więcej basu", 7f, 6f, 4.5f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    Treble("Więcej góry", 0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 4f, 5.5f, 6f),
    Speech("Mowa", -8f, -6f, -3f, 0f, 1.5f, 3f, 4f, 3f, 0f, -3f),
    ;

    val curve = EqualizerCurve(gains.toList())
}

/** Ustawienie korektora dla granej stacji. */
@Serializable
data class EqualizerState(
    val enabled: Boolean = false,
    /** Krzywa wspólna dla stacji bez własnego ustawienia. */
    val shared: EqualizerCurve = EqualizerPreset.Flat.curve,
    /** Własna krzywa tej stacji. */
    val own: EqualizerCurve? = null,
    /** Ostatnio ułożona ręcznie krzywa — wraca po wybraniu „Własne”. */
    val custom: EqualizerCurve? = null,
) {
    /** To, co słychać przy włączonym korektorze. */
    val curve: EqualizerCurve get() = own ?: shared

    val stationOnly: Boolean get() = own != null

    /** Zmienia krzywą tam, gdzie stacja ją bierze; przy okazji włącza korektor. */
    fun withCurve(curve: EqualizerCurve) =
        if (stationOnly) copy(enabled = true, own = curve) else copy(enabled = true, shared = curve)

    /** Włączenie zaczyna od bieżącej krzywej, wyłączenie wraca do wspólnej. */
    fun withStationOnly(only: Boolean) = copy(own = if (only) curve else null)

    /** null = ustawienie własne. */
    val preset: EqualizerPreset? get() = EqualizerPreset.entries.firstOrNull { it.curve == curve }
}

object Equalizer {
    /** Środki pasm w Hz — co oktawę, jak w klasycznych korektorach 10-pasmowych. */
    val Bands = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    const val MAX_GAIN = 12f

    fun coerce(gain: Float) = gain.coerceIn(-MAX_GAIN, MAX_GAIN)

    fun bandLabel(hz: Int) = if (hz >= 1_000) "${hz / 1_000}k" else "$hz"
}
