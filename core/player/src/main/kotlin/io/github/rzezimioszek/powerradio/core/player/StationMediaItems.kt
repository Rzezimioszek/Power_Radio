package io.github.rzezimioszek.powerradio.core.player

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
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
}

/** Mapowanie stacji na [MediaItem]. mediaId = [Station.id]. */
fun Station.toMediaItem(streamIndex: Int = 0, track: Track? = null): MediaItem {
    val stream = streams[streamIndex.coerceIn(streams.indices)]
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(stream.url.toUri())
        .apply { if (stream.format == StreamFormat.Hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .setMediaMetadata(metadata(streamIndex, track))
        .build()
}

/**
 * Metadane widoczne w powiadomieniu, na ekranie blokady i w Android Auto:
 * gdy znamy utwór, tytuł = utwór, a wykonawca = „wykonawca · stacja”;
 * w przeciwnym razie tytuł = nazwa stacji.
 */
fun Station.metadata(streamIndex: Int = 0, track: Track? = null): MediaMetadata =
    MediaMetadata.Builder()
        .setTitle(track?.title ?: name)
        .setArtist(
            when {
                track == null -> Genres.labels(genres).joinToString(" · ").ifEmpty { null }
                track.artist != null -> "${track.artist} · $name"
                else -> name
            },
        )
        .setStation(name)
        .setAlbumTitle(name)
        .setDisplayTitle(name)
        .setGenre(genres.firstOrNull()?.let(Genres::label))
        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
        // Logo w powiadomieniu, na ekranie blokady i w Android Auto (Media3 pobiera je sam).
        .setArtworkUri(logo?.toUri() ?: StationArtwork.fallback)
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setExtras(
            Bundle().apply {
                putInt(StationExtras.STREAM_INDEX, streamIndex)
                track?.let {
                    putString(StationExtras.TRACK_TITLE, it.title)
                    putString(StationExtras.TRACK_ARTIST, it.artist)
                }
            },
        )
        .build()

/** Utwór zapisany w metadanych (null, gdy stacja nie podaje, co gra). */
val MediaMetadata.track: Track?
    get() = extras?.getString(StationExtras.TRACK_TITLE)?.let { title ->
        Track(title = title, artist = extras?.getString(StationExtras.TRACK_ARTIST))
    }

/** Indeks strumienia zapisany w metadanych elementu (0, gdy brak). */
val MediaItem.streamIndex: Int
    get() = mediaMetadata.extras?.getInt(StationExtras.STREAM_INDEX) ?: 0
