package io.github.rzezimioszek.powerradio.core.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.data.DataPreferences
import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.data.remote.CoverFinder
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.player.audio.AudioTap
import io.github.rzezimioszek.powerradio.core.player.audio.SoundProcessor
import io.github.rzezimioszek.powerradio.core.player.audio.SoundRenderersFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject

/**
 * Serwis odtwarzania działający na pierwszym planie (foreground, typ mediaPlayback):
 * gra przy zgaszonym ekranie i zablokowanym telefonie, obsługuje powiadomienie, ekran blokady,
 * przyciski słuchawek/Bluetooth, pilota TV i Android Auto (drzewo przeglądania [StationLibrary]),
 * a także wyłącznik czasowy ([SleepTimer]).
 */
@AndroidEntryPoint
@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var repository: StationRepository
    @Inject lateinit var preferences: DataPreferences
    @Inject lateinit var coverFinder: CoverFinder
    @Inject lateinit var audioTap: AudioTap

    private val scope = MainScope()
    private var session: MediaLibrarySession? = null

    /** Stacje rozwiązane dla kolejki odtwarzania — synchroniczny dostęp dla słuchaczy odtwarzacza. */
    private val resolved = HashMap<String, Station>()

    private val library by lazy { StationLibrary(repository) }
    private var sleepTimer: SleepTimer? = null
    private var favoriteIds: Set<String> = emptySet()
    private val currentStationId = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        StationArtwork.fallback = "android.resource://$packageName/${R.drawable.artwork_fallback}".toUri()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Util.getUserAgent(this, "PowerRadio"))
            .setAllowCrossProtocolRedirects(true) // serwery strumieni często przekierowują między hostami
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(20_000)

        val sound = SoundProcessor(audioTap)
        val player = ExoPlayer.Builder(this, SoundRenderersFactory(this, sound, audioTap))
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, httpFactory)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pauza po odłączeniu słuchawek
            .setWakeMode(C.WAKE_MODE_NETWORK) // CPU i Wi-Fi aktywne przy zgaszonym ekranie
            .build()
        // „Następna stacja” po ostatniej wraca do pierwszej (strumienie na żywo nigdy się nie kończą).
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.addListener(LiveStreamGuard(player, ::stationFor))
        val nowPlaying = NowPlayingUpdater(player, ::stationFor, scope) { track ->
            if (preferences.coversEnabled.first()) coverFinder.find(track) else null
        }
        player.addListener(nowPlaying)
        scope.launch { preferences.coversEnabled.collect(nowPlaying::onCoversEnabled) }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId ?: return
                // Zmiana samych metadanych (nowy utwór) nie jest nowym odsłuchem.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && id == lastRecordedId) return
                lastRecordedId = id
                scope.launch { repository.onPlayed(id) }
            }
        })
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentStationId.value = mediaItem?.mediaId
                updateButtons()
            }
        })
        scope.launch {
            // Stacja może mieć własne ustawienie korektora.
            currentStationId.flatMapLatest(preferences::equalizer).collect { sound.curve = if (it.enabled) it.curve else null }
        }
        sleepTimer = SleepTimer(player, ::onSleepTimerChanged).also(player::addListener)

        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .apply { sessionActivity()?.let(::setSessionActivity) }
            .build()
        updateButtons()
        scope.launch {
            repository.favoriteIds.collect {
                favoriteIds = it
                updateButtons()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        sleepTimer?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private var lastRecordedId: String? = null

    private fun stationFor(id: String): Station? = resolved[id]

    private suspend fun resolve(id: String): Station? =
        (resolved[id] ?: repository.station(id))?.also { resolved[it.id] = it }

    private fun List<Station>.cache() = onEach { resolved[it.id] = it }

    /** Kliknięcie w powiadomienie otwiera aplikację (na TV — aktywność z launchera Leanback). */
    private fun sessionActivity(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?: packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Koniec wyłącznika trafia do extras sesji — widzą go UI aplikacji i przycisk w powiadomieniu. */
    private fun onSleepTimerChanged(endsAtMillis: Long?) {
        session?.setSessionExtras(
            Bundle().apply { endsAtMillis?.let { putLong(StationCommands.EXTRA_SLEEP_ENDS_AT, it) } },
        )
        updateButtons()
    }

    /**
     * Przyciski obok sterowania w powiadomieniu, na ekranie blokady i w Android Auto:
     * serce (ulubione) i wyłącznik czasowy.
     */
    private fun updateButtons() {
        val session = session ?: return
        val stationId = session.player.currentMediaItem?.mediaId
        val isFavorite = stationId != null && stationId in favoriteIds
        val timerEnds = sleepTimer?.endsAtMillis
        val buttons = buildList {
            if (stationId != null) {
                add(
                    CommandButton.Builder(if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                        .setDisplayName(if (isFavorite) "Usuń z ulubionych" else "Dodaj do ulubionych")
                        .setSessionCommand(ToggleFavorite)
                        .setSlots(CommandButton.SLOT_OVERFLOW)
                        .build(),
                )
            }
            add(
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(R.drawable.ic_sleep_timer)
                    .setDisplayName(
                        if (timerEnds == null) {
                            "Wyłącznik czasowy"
                        } else {
                            // Godzina, a nie „zostało N min” — etykieta nie musi się odświeżać co minutę.
                            "Wyłączy się o ${DateFormat.getTimeFormat(this@PlaybackService).format(Date(timerEnds))}"
                        },
                    )
                    .setSessionCommand(CycleSleepTimer)
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        session.setMediaButtonPreferences(buttons)
    }

    /**
     * Drzewo przeglądania (Android Auto, asystent) i rozwiązywanie elementów po mediaId.
     * Klienci wysyłają tylko mediaId lub zapytanie — adres strumienia ustala serwis.
     */
    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(SetSleepTimer)
                        .add(CycleSleepTimer)
                        .add(ToggleFavorite)
                        .build(),
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                StationCommands.SET_SLEEP_TIMER -> sleepTimer?.set(args.getInt(StationCommands.ARG_MINUTES))
                StationCommands.CYCLE_SLEEP_TIMER -> sleepTimer?.cycle()
                StationCommands.TOGGLE_FAVORITE -> session.player.currentMediaItem?.mediaId?.let { id ->
                    scope.launch { repository.toggleFavorite(id) }
                }
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(library.root(), LibraryParams.Builder().setExtras(library.rootExtras()).build()),
        )

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val items = library.children(parentId) ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            LibraryResult.ofItemList(items.page(page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            library.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future {
            val count = library.search(query).size
            session.notifySearchResultChanged(browser, query, count, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val items = library.searchResults(query, library.search(query))
            LibraryResult.ofItemList(items.page(page, pageSize), params)
        }

        /**
         * Wybór w aucie, polecenie głosowe albo lista z aplikacji → kolejka odtwarzania
         * (szczegóły w [StationLibrary.queueFor]).
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val queue = library.queueFor(mediaItems, startIndex.coerceAtLeast(0))
                ?: throw UnsupportedOperationException("Nie znaleziono stacji")
            MediaSession.MediaItemsWithStartPosition(
                queue.stations.cache().map { it.toMediaItem() },
                queue.startIndex,
                C.TIME_UNSET,
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future {
            mediaItems.flatMap { item ->
                val query = item.requestMetadata.searchQuery
                if (item.mediaId.isEmpty() && query != null) {
                    library.search(query).take(1).cache().map { it.toMediaItem() }
                } else {
                    listOfNotNull(resolve(LibraryIds.split(item.mediaId).second)?.toMediaItem())
                }
            }
        }

        /**
         * Wznowienie z systemu: przycisk Play na słuchawkach/w aucie przy zamkniętej aplikacji
         * albo karta „ostatnio odtwarzane” w panelu multimediów. Kolejka = lista, z której
         * pochodzi ostatnia stacja (ulubione lub kuratorowana), żeby działało „następna/poprzednia”.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val queue = library.defaultQueue() ?: throw UnsupportedOperationException("Brak stacji do wznowienia")
            MediaSession.MediaItemsWithStartPosition(
                queue.stations.cache().map { it.toMediaItem() },
                queue.startIndex,
                C.TIME_UNSET,
            )
        }
    }

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return this
        val from = (page.toLong() * pageSize).coerceIn(0, size.toLong()).toInt()
        val to = (from + pageSize).coerceIn(from, size)
        return subList(from, to)
    }

    private companion object {
        val SetSleepTimer = SessionCommand(StationCommands.SET_SLEEP_TIMER, Bundle.EMPTY)
        val CycleSleepTimer = SessionCommand(StationCommands.CYCLE_SLEEP_TIMER, Bundle.EMPTY)
        val ToggleFavorite = SessionCommand(StationCommands.TOGGLE_FAVORITE, Bundle.EMPTY)
    }
}
