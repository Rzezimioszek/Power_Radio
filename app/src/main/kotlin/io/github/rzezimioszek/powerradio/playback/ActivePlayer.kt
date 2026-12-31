package io.github.rzezimioszek.powerradio.playback

import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.core.ui.PlayerActions
import io.github.rzezimioszek.powerradio.remote.RemoteClient
import io.github.rzezimioszek.powerradio.remote.RemoteMessage
import io.github.rzezimioszek.powerradio.remote.RemoteStatus
import io.github.rzezimioszek.powerradio.remote.TvState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Odtwarzacz, którym steruje interfejs: ten w telefonie albo — po połączeniu — w telewizorze. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ActivePlayer @Inject constructor(
    private val local: PlaybackConnection,
    private val remote: RemoteClient,
    private val repository: StationRepository,
) : PlayerActions {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val target: PlayerActions get() = if (remote.isConnected) tvActions else local

    val nowPlaying: Flow<NowPlaying?> = remote.status.map { it is RemoteStatus.Connected }.distinctUntilChanged().flatMapLatest { connected ->
        if (!connected) return@flatMapLatest local.nowPlaying
        val tv = remote.status.map { (it as? RemoteStatus.Connected)?.tv?.toNowPlaying() }.distinctUntilChanged()
        // Serce pokazuje ulubione telefonu, bo to jego listę widać na ekranie.
        combine(tv, repository.favoriteIds) { now, favorites -> now?.copy(isFavorite = now.station.id in favorites) }
    }

    override fun playStation(station: Station, queue: List<Station>) = target.playStation(station, queue)
    override fun togglePlayPause() = target.togglePlayPause()
    override fun next() = target.next()
    override fun previous() = target.previous()
    override fun setSleepTimer(minutes: Int) = target.setSleepTimer(minutes)

    override fun toggleFavorite(station: Station) {
        scope.launch {
            // Stacja wybrana na telewizorze może być telefonowi nieznana.
            repository.remember(listOf(station))
            repository.toggleFavorite(station.id)
        }
    }

    private inner class Remote : PlayerActions {
        override fun playStation(station: Station, queue: List<Station>) {
            val position = queue.indexOfFirst { it.id == station.id }.coerceAtLeast(0)
            val near = queue.subList((position - QUEUE_RADIUS).coerceAtLeast(0), (position + QUEUE_RADIUS + 1).coerceAtMost(queue.size))
            remote.send(RemoteMessage.Play(station, near))
        }

        override fun togglePlayPause() = remote.send(RemoteMessage.TogglePlayPause)
        override fun next() = remote.send(RemoteMessage.Next)
        override fun previous() = remote.send(RemoteMessage.Previous)
        override fun setSleepTimer(minutes: Int) = remote.send(RemoteMessage.SleepTimer(minutes))
        override fun toggleFavorite(station: Station) = this@ActivePlayer.toggleFavorite(station)
    }

    private val tvActions: PlayerActions = Remote()

    private fun TvState.toNowPlaying(): NowPlaying? {
        val station = station ?: return null
        return NowPlaying(
            station = station,
            track = track,
            cover = cover,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            error = error,
            sleepTimerEndsAt = sleepTimerLeftMs?.let { System.currentTimeMillis() + it },
        )
    }

    private companion object {
        const val QUEUE_RADIUS = 25
    }
}
