package io.github.rzezimioszek.powerradio.core.ui

import io.github.rzezimioszek.powerradio.core.model.Cover
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Track

/** Stan odtwarzania potrzebny UI — wspólny dla telefonu, tabletu i TV. */
data class NowPlaying(
    val station: Station,
    val track: Track? = null,
    val cover: Cover? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isFavorite: Boolean = false,
    val error: String? = null,
    /** Koniec wyłącznika czasowego (ms od epoki) albo null, gdy wyłączony. */
    val sleepTimerEndsAt: Long? = null,
)

/** Akcje odtwarzacza wywoływane z UI. */
interface PlayerActions {
    /** Odtwarza [station]; „następna/poprzednia” poruszają się po [queue] (lista, z której wybrano). */
    fun playStation(station: Station, queue: List<Station>)
    fun togglePlayPause()
    fun next()
    fun previous()
    fun toggleFavorite(station: Station)

    /** Wyłącznik czasowy za [minutes] minut (0 = wyłącz). */
    fun setSleepTimer(minutes: Int) = Unit
}
