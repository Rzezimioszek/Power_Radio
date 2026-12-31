package io.github.rzezimioszek.powerradio.core.model

/** Dźwięk słyszany w tej chwili — źródło dla wizualizacji. */
fun interface WaveformSource {
    /**
     * Wypełnia [out] ostatnimi próbkami (mono, −1…1) kończącymi się na tym, co właśnie słychać.
     * Zwraca częstotliwość próbkowania albo 0, gdy nic nie gra ([out] jest wtedy wyzerowane).
     */
    fun read(out: FloatArray): Int
}
