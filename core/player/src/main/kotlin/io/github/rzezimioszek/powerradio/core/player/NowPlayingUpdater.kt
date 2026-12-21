package io.github.rzezimioszek.powerradio.core.player

import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Track

/**
 * Przenosi „teraz gra” z metadanych strumienia (ICY w Icecast/Shoutcast, ID3 w HLS)
 * do metadanych bieżącego elementu, żeby widziały je UI, powiadomienie i Android Auto.
 */
internal class NowPlayingUpdater(
    private val player: Player,
    private val stationLookup: (String) -> Station?,
) : Player.Listener {

    override fun onMetadata(metadata: Metadata) {
        val item = player.currentMediaItem ?: return
        val station = stationLookup(item.mediaId) ?: return
        val track = metadata.toTrack(station) ?: return
        val newTrack = track.value
        if (newTrack == item.mediaMetadata.track) return

        // Ten sam adres strumienia, więc ExoPlayer podmienia tylko metadane, bez przerwy w dźwięku.
        player.replaceMediaItem(player.currentMediaItemIndex, station.toMediaItem(item.streamIndex, newTrack))
    }

    /** null = brak informacji o utworze w tym pakiecie; Some(null) = stacja wyczyściła tytuł. */
    private fun Metadata.toTrack(station: Station): Optional? {
        var icyTitle: String? = null
        var hasIcy = false
        var id3Title: String? = null
        var id3Artist: String? = null
        for (i in 0 until length()) {
            when (val entry = get(i)) {
                is IcyInfo -> { hasIcy = true; icyTitle = entry.title }
                is TextInformationFrame -> when (entry.id) {
                    "TIT2" -> id3Title = entry.values.firstOrNull()
                    "TPE1" -> id3Artist = entry.values.firstOrNull()
                }
            }
        }
        return when {
            !id3Title.isNullOrBlank() -> Optional(Track(id3Title.trim(), id3Artist?.trim()?.ifEmpty { null }))
            hasIcy -> Optional(Track.fromStreamTitle(icyTitle, station.name))
            else -> null
        }
    }

    private class Optional(val value: Track?)
}
