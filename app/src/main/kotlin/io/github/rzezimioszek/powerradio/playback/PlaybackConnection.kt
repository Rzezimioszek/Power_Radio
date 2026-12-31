package io.github.rzezimioszek.powerradio.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.player.PlaybackService
import io.github.rzezimioszek.powerradio.core.player.StationCommands
import io.github.rzezimioszek.powerradio.core.player.cover
import io.github.rzezimioszek.powerradio.core.player.track
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.core.ui.PlayerActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Jedno połączenie z [PlaybackService] dla całej aplikacji: ekranu głównego, trybu AOD
 * i wygaszacza ekranu. Kontroler żyje tylko wtedy, gdy ktoś obserwuje [nowPlaying]
 * (plus 5 s zapasu na obrót ekranu), więc nie trzyma serwisu bez potrzeby.
 */
@Singleton
class PlaybackConnection @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: StationRepository,
) : PlayerActions {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null

    private val playback = callbackFlow<NowPlaying?> {
        // Zdarzenia odtwarzacza i sesji zbieramy w kanał, żeby stan składać po kolei, a nie równolegle.
        val changes = Channel<Unit>(Channel.CONFLATED)
        val c = try {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .setListener(object : MediaController.Listener {
                    // Extras sesji niosą stan wyłącznika czasowego.
                    override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                        changes.trySend(Unit)
                    }
                })
                .buildAsync()
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Nie udało się połączyć z serwisem odtwarzania", e)
            close()
            return@callbackFlow
        }
        controller = c
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                changes.trySend(Unit)
            }
        }
        c.addListener(listener)
        changes.trySend(Unit)
        launch {
            var station: Station? = null
            for (change in changes) {
                val id = c.currentMediaItem?.mediaId
                if (station?.id != id) station = id?.let { repository.station(it) }
                // Po zawieszeniu stan mógł się zmienić — wtedy kolejne zdarzenie i tak przyjdzie.
                if (c.currentMediaItem?.mediaId != id) continue
                send(station?.let { c.nowPlaying(it) })
            }
        }
        awaitClose {
            c.removeListener(listener)
            c.release()
            if (controller === c) controller = null
        }
    }

    /** Co gra teraz (null = nic nie wybrano albo brak połączenia). */
    val nowPlaying: StateFlow<NowPlaying?> = combine(
        playback.onStart { emit(null) },
        repository.favoriteIds.onStart { emit(emptySet()) },
    ) { now, favorites -> now?.copy(isFavorite = now.station.id in favorites) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    override fun playStation(station: Station, queue: List<Station>) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId == station.id) {
            c.ensurePlaying()
            return
        }
        val full = queue.ifEmpty { listOf(station) }
        val position = full.indexOfFirst { it.id == station.id }.takeIf { it >= 0 } ?: return
        // Katalog kilku krajów to tysiące stacji; do przełączania wystarczy okolica wybranej.
        val from = (position - QUEUE_RADIUS).coerceAtLeast(0)
        val stations = full.subList(from, (position + QUEUE_RADIUS + 1).coerceAtMost(full.size))
        val index = position - from
        val playlistMatches = c.mediaItemCount == stations.size &&
            stations.indices.all { c.getMediaItemAt(it).mediaId == stations[it].id }
        if (playlistMatches) {
            c.seekToDefaultPosition(index)
        } else {
            // Wysyłamy tylko mediaId — serwis sam dobiera adres strumienia (i zapasowe).
            c.setMediaItems(stations.map { MediaItem.Builder().setMediaId(it.id).build() }, index, C.TIME_UNSET)
        }
        c.ensurePlaying()
    }

    override fun togglePlayPause() {
        val c = controller ?: return
        if (c.currentMediaItem == null) return
        if (c.playWhenReady && c.playbackState != Player.STATE_IDLE) c.pause() else c.ensurePlaying()
    }

    override fun next() {
        val c = controller ?: return
        c.seekToNextMediaItem()
        c.ensurePlaying()
    }

    override fun previous() {
        val c = controller ?: return
        c.seekToPreviousMediaItem()
        c.ensurePlaying()
    }

    override fun toggleFavorite(station: Station) {
        scope.launch { repository.toggleFavorite(station.id) }
    }

    override fun setSleepTimer(minutes: Int) {
        val c = controller ?: return
        c.sendCustomCommand(
            SessionCommand(StationCommands.SET_SLEEP_TIMER, Bundle.EMPTY),
            Bundle().apply { putInt(StationCommands.ARG_MINUTES, minutes) },
        )
    }

    /**
     * Przekazuje odtwarzanie innemu urządzeniu: zatrzymuje je tutaj i zwraca stację z najbliższą
     * okolicą kolejki. null, gdy nic nie gra.
     */
    suspend fun handOver(): Pair<Station, List<Station>>? {
        val c = controller ?: return null
        if (c.currentMediaItem == null || !c.playWhenReady || c.playbackState == Player.STATE_IDLE) return null
        val index = c.currentMediaItemIndex
        val range = (index - HAND_OVER_RADIUS).coerceAtLeast(0)..(index + HAND_OVER_RADIUS).coerceAtMost(c.mediaItemCount - 1)
        val ids = range.map { c.getMediaItemAt(it).mediaId }
        val station = repository.station(c.currentMediaItem?.mediaId ?: return null) ?: return null
        val queue = ids.mapNotNull { repository.station(it) }
        c.pause()
        return station to queue
    }

    private fun Player.ensurePlaying() {
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }

    private fun MediaController.nowPlaying(station: Station) = NowPlaying(
        station = station,
        track = currentMediaItem?.mediaMetadata?.track,
        cover = currentMediaItem?.mediaMetadata?.cover,
        isPlaying = playWhenReady && playerError == null,
        isBuffering = playWhenReady && playbackState == Player.STATE_BUFFERING,
        error = playerError?.let(::describe),
        sleepTimerEndsAt = sessionExtras
            .getLong(StationCommands.EXTRA_SLEEP_ENDS_AT)
            .takeIf { it > 0 },
    )

    private fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> "Brak połączenia — ponawiam…"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        -> "Stacja nie odpowiada — próbuję innego serwera…"
        else -> "Nie można odtworzyć strumienia"
    }

    private companion object {
        const val TAG = "PlaybackConnection"
        const val QUEUE_RADIUS = 100
        const val HAND_OVER_RADIUS = 25
    }
}
