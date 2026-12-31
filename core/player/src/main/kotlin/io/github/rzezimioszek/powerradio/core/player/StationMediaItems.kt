package io.github.rzezimioszek.powerradio.core.player

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import io.github.rzezimioszek.powerradio.core.model.Cover
import io.github.rzezimioszek.powerradio.core.model.Genres
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StreamFormat
import io.github.rzezimioszek.powerradio.core.model.Track

/** Polecenia serwisu dostępne dla kontrolerów (UI aplikacji, powiadomienie, Android Auto). */
object StationCommands {
    /** Ustawia wyłącznik czasowy; argument [ARG_MINUTES] (0 = wyłącz). */
    const val SET_SLEEP_TIMER = "power_radio.SET_SLEEP_TIMER"
    const val ARG_MINUTES = "minutes"

    /** Kolejny wariant wyłącznika (15 → 30 → … → wyłączony) — przycisk w powiadomieniu i w aucie. */
    const val CYCLE_SLEEP_TIMER = "power_radio.CYCLE_SLEEP_TIMER"

    /** Dodaje/usuwa bieżącą stację z ulubionych — przycisk serca w powiadomieniu i w aucie. */
    const val TOGGLE_FAVORITE = "power_radio.TOGGLE_FAVORITE"

    /** Klucz w extras sesji: koniec wyłącznika czasowego w ms od epoki (brak = wyłączony). */
    const val EXTRA_SLEEP_ENDS_AT = "power_radio.sleep_ends_at"
}

/**
 * Grafika zastępcza dla stacji bez logotypu. Każdy element musi mieć grafikę: inaczej po przejściu
 * ze stacji z logo Media3 potrafi nadpisać metadane dla Android Auto starszymi (spóźnione
 * wczytanie poprzedniego logo). Adres `android.resource://` ustawia serwis.
 */
internal object StationArtwork {
    @Volatile var fallback: android.net.Uri? = null
}

/** Klucze w [MediaMetadata.extras], z których korzysta UI. */
object StationExtras {
    /** Indeks strumienia stacji, który aktualnie gra (przełączany przy awarii). */
    const val STREAM_INDEX = "power_radio.stream_index"

    /** Tytuł i wykonawca utworu z metadanych strumienia (brak, gdy stacja nie podaje). */
    const val TRACK_TITLE = "power_radio.track_title"
    const val TRACK_ARTIST = "power_radio.track_artist"

    /** Okładka utworu i jej strona w katalogu (brak, gdy nie znaleziono). */
    const val COVER_URL = "power_radio.cover_url"
    const val COVER_LINK = "power_radio.cover_link"
}

/** Mapowanie stacji na [MediaItem]. mediaId = [Station.id]. */
fun Station.toMediaItem(streamIndex: Int = 0, track: Track? = null, cover: Cover? = null): MediaItem {
    val stream = streams[streamIndex.coerceIn(streams.indices)]
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(stream.url.toUri())
        .apply { if (stream.format == StreamFormat.Hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .setMediaMetadata(metadata(streamIndex, track, cover))
        .build()
}

/**
 * Metadane widoczne w powiadomieniu, na ekranie blokady i w Android Auto:
 * w pierwszej linii stacja, w drugiej „wykonawca – utwór”, a gdy stacja go nie podaje — gatunki.
 * Auto i system czytają różne pola (display title/subtitle albo title/artist), więc obie pary są takie same.
 */
fun Station.metadata(streamIndex: Int = 0, track: Track? = null, cover: Cover? = null): MediaMetadata {
    val secondLine = secondLine(track)
    return MediaMetadata.Builder()
        .setTitle(name)
        .setArtist(secondLine)
        .setSubtitle(secondLine)
        .setStation(name)
        .setAlbumTitle(name)
        .setDisplayTitle(name)
        .setGenre(genres.firstOrNull()?.let(Genres::label))
        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
        // Okładka albo logo w powiadomieniu, na ekranie blokady i w Android Auto (Media3 pobiera je sam).
        .setArtworkUri((cover?.imageUrl ?: logo)?.toUri() ?: StationArtwork.fallback)
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setExtras(
            Bundle().apply {
                putInt(StationExtras.STREAM_INDEX, streamIndex)
                track?.let {
                    putString(StationExtras.TRACK_TITLE, it.title)
                    putString(StationExtras.TRACK_ARTIST, it.artist)
                }
                cover?.let {
                    putString(StationExtras.COVER_URL, it.imageUrl)
                    putString(StationExtras.COVER_LINK, it.link)
                }
            },
        )
        .build()
}

internal fun Station.secondLine(track: Track?): String? =
    if (track != null) {
        listOfNotNull(track.artist, track.title).joinToString(" – ")
    } else {
        Genres.labels(genres).joinToString(" · ").ifEmpty { null }
    }

/** Utwór zapisany w metadanych (null, gdy stacja nie podaje, co gra). */
val MediaMetadata.track: Track?
    get() = extras?.getString(StationExtras.TRACK_TITLE)?.let { title ->
        Track(title = title, artist = extras?.getString(StationExtras.TRACK_ARTIST))
    }

/** Okładka zapisana w metadanych (null, gdy nie znaleziono albo wyłączono okładki). */
val MediaMetadata.cover: Cover?
    get() = extras?.getString(StationExtras.COVER_URL)?.let { Cover(it, extras?.getString(StationExtras.COVER_LINK)) }

/** Indeks strumienia zapisany w metadanych elementu (0, gdy brak). */
val MediaItem.streamIndex: Int
    get() = mediaMetadata.extras?.getInt(StationExtras.STREAM_INDEX) ?: 0
