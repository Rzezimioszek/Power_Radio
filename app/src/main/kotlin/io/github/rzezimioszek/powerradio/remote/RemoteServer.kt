package io.github.rzezimioszek.powerradio.remote

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.core.data.DataPreferences
import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import io.github.rzezimioszek.powerradio.core.model.EqualizerState
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import io.github.rzezimioszek.powerradio.screen.AmbientActivity
import io.github.rzezimioszek.powerradio.screen.AppScreens
import io.github.rzezimioszek.powerradio.screen.ScreenSettingsRepository
import io.github.rzezimioszek.powerradio.screen.VisualizerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Prośba telefonu o sparowanie, pokazywana na ekranie telewizora. */
data class PairingRequest(val phone: String, val code: String)

/**
 * Strona telewizora: przyjmuje polecenia sparowanych telefonów. Działa, gdy aplikacja jest widoczna
 * albo gra w tle (i jeszcze [IDLE_MS] po zatrzymaniu, żeby dało się wznowić z telefonu).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class RemoteServer @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val store: RemoteStore,
    private val screens: AppScreens,
    private val connection: PlaybackConnection,
    private val repository: StationRepository,
    private val settings: ScreenSettingsRepository,
    private val preferences: DataPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val gate = PairingGate(SystemClock::elapsedRealtime)
    private val sessions = AtomicInteger()

    val enabled: Flow<Boolean> get() = store.enabled
    val phoneCount: Flow<Int> get() = store.paired.map { it.size }

    private val _address = MutableStateFlow<String?>(null)
    /** Adres do wpisania w telefonie, gdy telewizor nie pojawia się na liście. */
    val address: StateFlow<String?> = _address.asStateFlow()

    private val _pairing = MutableStateFlow<PairingRequest?>(null)
    val pairing: StateFlow<PairingRequest?> = _pairing.asStateFlow()

    /** Zmiana wartości zrywa wszystkie połączenia (wyłączenie, zapomnienie telefonów, odrzucenie). */
    private val epoch = MutableStateFlow(0)

    fun setEnabled(enabled: Boolean) {
        scope.launch { store.setEnabled(enabled) }
    }

    fun forgetPhones() {
        scope.launch {
            store.forgetAll()
            epoch.value++
        }
    }

    /** Wstecz na ekranie z kodem. */
    fun declinePairing() {
        if (_pairing.value == null) return
        _pairing.value = null
        epoch.value++
    }

    fun start() {
        scope.launch {
            while (true) {
                combine(store.enabled, screens.isTvUi, screens.top) { on, tv, top -> on && tv && top != null }.first { it }
                coroutineScope {
                    val server = launch { serve() }
                    awaitIdle()
                    server.cancelAndJoin()
                }
            }
        }
    }

    /** Wraca, gdy serwer nie jest już potrzebny. */
    private suspend fun awaitIdle() {
        val isPlaying = connection.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged()
        combine(store.enabled, screens.top, isPlaying) { on, top, playing ->
            when {
                !on -> 0L
                top != null || playing -> null
                else -> IDLE_MS
            }
        }.distinctUntilChanged().transformLatest { wait ->
            if (wait != null) {
                delay(wait)
                emit(Unit)
            }
        }.first()
    }

    private suspend fun serve() = withContext(Dispatchers.IO) {
        val socket = try {
            try { ServerSocket(DEFAULT_PORT) } catch (_: IOException) { ServerSocket(0) }
        } catch (e: IOException) {
            Log.w(TAG, "Sterowanie z telefonu niedostępne", e)
            awaitCancellation()
        }
        try {
            closing(socket) {
                _address.value = localAddress()?.let { if (socket.localPort == DEFAULT_PORT) it else "$it:${socket.localPort}" }
                val id = store.ownId()
                launch { advertise(context, id, tvName(), socket.localPort) }
                // Wspólny stan dla wszystkich telefonów; liczony tylko wtedy, gdy któryś jest połączony.
                val state = state().shareIn(this, SharingStarted.WhileSubscribed(), replay = 1)
                val handshake = TvHandshake(id, tvName(), gate, phones)
                while (true) {
                    val client = socket.accept()
                    if (sessions.incrementAndGet() > MAX_SESSIONS) {
                        sessions.decrementAndGet()
                        client.close()
                        continue
                    }
                    launch {
                        try {
                            RemoteLink(client).let { link -> closing(link) { session(link, handshake, state) } }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Cokolwiek przyśle sieć, kończy najwyżej to jedno połączenie.
                            Log.i(TAG, "Telefon rozłączony: ${e.message}")
                        } finally {
                            client.close()
                            sessions.decrementAndGet()
                        }
                    }
                }
            }
        } catch (e: IOException) {
            // Zamknięte gniazdo to zwykły koniec pracy serwera.
            Log.i(TAG, "Serwer zatrzymany: ${e.message}")
        } finally {
            _address.value = null
        }
    }

    private suspend fun session(link: RemoteLink, handshake: TvHandshake, state: Flow<TvState>) = coroutineScope {
        val started = epoch.value
        val guard = launch {
            epoch.first { it != started }
            link.close()
        }
        handshake.run(link)
        val pings = launch {
            while (true) {
                delay(RemoteLink.PING_MS)
                link.sendOrClose(RemoteMessage.Ping)
            }
        }
        val states = launch { state.conflate().collect { link.sendOrClose(RemoteMessage.State(it)) } }
        try {
            while (true) {
                val command = link.read() as? RemoteMessage.Command ?: continue
                val done = withContext(Dispatchers.Main) { execute(command) }
                if (!done) link.sendOrClose(RemoteMessage.NotVisible)
            }
        } finally {
            pings.cancel()
            states.cancel()
            guard.cancel()
        }
    }

    private fun RemoteLink.sendOrClose(message: RemoteMessage) {
        try {
            send(message)
        } catch (_: IOException) {
            close() // czytająca pętla zakończy sesję
        }
    }

    private val phones = object : TvHandshake.Phones {
        override suspend fun key(clientId: String) = store.key(clientId)
        override suspend fun save(clientId: String, name: String, key: ByteArray) = store.save(clientId, name, key)

        override suspend fun showCode(phone: String, code: String): Boolean = withContext(Dispatchers.Main) {
            val top = screens.top.value ?: return@withContext false
            _pairing.value = PairingRequest(phone, code)
            top.startActivity(Intent(top, PairingActivity::class.java))
            true
        }

        override suspend fun hideCode() {
            _pairing.value = null
        }
    }

    /** false, gdy polecenie wymaga widocznej aplikacji, a jest ona w tle. */
    private suspend fun execute(command: RemoteMessage.Command): Boolean {
        when (command) {
            is RemoteMessage.Play -> {
                val queue = command.queue.ifEmpty { listOf(command.station) }
                repository.remember(queue + command.station)
                connection.playStation(command.station, queue)
            }
            RemoteMessage.TogglePlayPause -> connection.togglePlayPause()
            RemoteMessage.Next -> connection.next()
            RemoteMessage.Previous -> connection.previous()
            is RemoteMessage.SleepTimer -> connection.setSleepTimer(command.minutes.coerceIn(0, MAX_TIMER_MINUTES))
            is RemoteMessage.Volume -> setVolume(command.percent.coerceIn(0, 100))
            is RemoteMessage.VolumeStep -> audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (command.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI,
            )
            is RemoteMessage.Visual -> {
                val changed = settings.settings.first().withVisual(command.mode)
                settings.setShowCovers(changed.showCovers)
                settings.setVisual(changed.visual)
            }
            is RemoteMessage.SetEqualizer -> preferences.setEqualizer(command.stationId, command.state.cleaned())
            is RemoteMessage.Effect -> {
                val top = screens.top.value ?: return false
                settings.setVisualEffect(command.effect)
                if (top !is VisualizerActivity) VisualizerActivity.start(top)
                if (top is AmbientActivity) top.finish()
            }
            is RemoteMessage.Screen -> return show(command.screen)
        }
        return true
    }

    private fun show(screen: TvScreen): Boolean {
        val top = screens.top.value ?: return false
        when (screen) {
            TvScreen.Ambient -> AmbientActivity.start(top, AmbientActivity.Mode.Ambient)
            TvScreen.Black -> AmbientActivity.start(top, AmbientActivity.Mode.Black)
            TvScreen.Visualizer -> if (top !is VisualizerActivity) VisualizerActivity.start(top)
            TvScreen.Main, TvScreen.Hidden -> Unit
        }
        val replaced = if (top is VisualizerActivity) screen != TvScreen.Visualizer else top is AmbientActivity && (screen == TvScreen.Main || screen == TvScreen.Visualizer)
        if (replaced) top.finish()
        return true
    }

    private fun setVolume(percent: Int) {
        if (audio.isVolumeFixed) return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (percent * max / 100f).roundToInt(), 0)
    }

    private fun volume(): Int? {
        if (audio.isVolumeFixed) return null
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()
    }

    /** Android nie ma publicznego zdarzenia zmiany głośności, więc pytamy co chwilę (tylko przy połączonym telefonie). */
    private val volumes = flow {
        while (true) {
            emit(volume())
            delay(VOLUME_POLL_MS)
        }
    }.distinctUntilChanged()

    private fun state(): Flow<TvState> {
        val equalizer = connection.nowPlaying.map { it?.station?.id }.distinctUntilChanged().flatMapLatest(preferences::equalizer)
        val screen = combine(screens.top, settings.settings, settings.visualEffect) { top, settings, effect ->
            TvState(
                visual = settings.visual,
                still = settings.still,
                effect = effect,
                screen = when {
                    top == null -> TvScreen.Hidden
                    top is VisualizerActivity -> TvScreen.Visualizer
                    top is AmbientActivity -> if (top.isBlack) TvScreen.Black else TvScreen.Ambient
                    else -> TvScreen.Main
                },
            )
        }
        return combine(connection.nowPlaying, screen, equalizer, volumes) { now: NowPlaying?, state, eq, volume ->
            state.copy(
                station = now?.station,
                track = now?.track,
                cover = now?.cover,
                isPlaying = now?.isPlaying == true,
                isBuffering = now?.isBuffering == true,
                error = now?.error,
                sleepTimerLeftMs = now?.sleepTimerEndsAt?.let { (it - System.currentTimeMillis()).coerceAtLeast(0) },
                equalizer = eq,
                volume = volume,
            )
        }.distinctUntilChanged()
    }

    private fun tvName(): String =
        cleanName(Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL)

    private companion object {
        const val TAG = "PowerRadioRemote"
        const val IDLE_MS = 10 * 60_000L
        const val MAX_SESSIONS = 8
        const val VOLUME_POLL_MS = 1_000L
        const val MAX_TIMER_MINUTES = 24 * 60
    }
}

/** Krzywa z sieci przechodzi tę samą kontrolę zakresu co zapisana w ustawieniach. */
private fun EqualizerState.cleaned(): EqualizerState {
    fun EqualizerCurve.checked() = EqualizerCurve.decode(encode())
    return copy(shared = shared.checked() ?: EqualizerState().shared, own = own?.checked(), custom = custom?.checked())
}
