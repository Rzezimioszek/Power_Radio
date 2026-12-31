package io.github.rzezimioszek.powerradio.remote

import android.content.Context
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import io.github.rzezimioszek.powerradio.screen.AppScreens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

/** Telewizor na liście wyboru; [id] jest null dla adresu wpisanego ręcznie. */
data class RemoteTv(
    val id: String?,
    val name: String,
    val host: String,
    val port: Int,
    val isPaired: Boolean = false,
    /** Właśnie widoczny w sieci (sparowany może być wyłączony). */
    val isOnline: Boolean = true,
)

/** Co się dzieje z połączeniem telefonu z telewizorem. */
sealed interface RemoteStatus {
    data object Off : RemoteStatus
    data class Connecting(val name: String) : RemoteStatus
    /** Telewizor pokazuje kod; [attemptsLeft] jest null przed pierwszą próbą. */
    data class EnterCode(val name: String, val attemptsLeft: Int?, val isChecking: Boolean = false) : RemoteStatus
    data class Connected(val name: String, val tv: TvState?) : RemoteStatus
}

/**
 * Strona telefonu: szuka telewizorów, paruje się i steruje wybranym. Połączenie trwa, dopóki
 * aplikacja jest widoczna (z krótkim zapasem); po powrocie wraca samo. Telewizor gra niezależnie od niego.
 */
@Singleton
class RemoteClient @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val store: RemoteStore,
    private val screens: AppScreens,
    private val local: PlaybackConnection,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var outgoing: Channel<RemoteMessage.Command>? = null
    private val codes = Channel<String>(Channel.CONFLATED)

    private val _status = MutableStateFlow<RemoteStatus>(RemoteStatus.Off)
    val status: StateFlow<RemoteStatus> = _status.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Krótkie komunikaty dla użytkownika. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val found = discoverTvs(context).onStart { emit(emptyList()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    /** Sparowane i znalezione w sieci. Szuka tylko wtedy, gdy ktoś patrzy na listę. */
    val tvs: Flow<List<RemoteTv>> = combine(store.paired, found) { paired, found ->
        val saved = paired.mapNotNull { device ->
            val online = found.firstOrNull { it.id == device.id }
            val host = online?.host ?: device.host ?: return@mapNotNull null
            RemoteTv(device.id, online?.name ?: device.name, host, online?.port ?: device.port, isPaired = true, isOnline = online != null)
        }
        saved + found.filter { tv -> saved.none { it.id == tv.id } }.map { RemoteTv(it.id, it.name, it.host, it.port) }
    }

    val isConnected: Boolean get() = _status.value is RemoteStatus.Connected

    fun connect(tv: RemoteTv) {
        job?.cancel()
        _status.value = RemoteStatus.Connecting(tv.name)
        job = scope.launch { control(tv) }
    }

    /** Łączy z adresem wpisanym ręcznie; false, gdy to nie jest adres. */
    fun connect(address: String): Boolean {
        val (host, port) = parseAddress(address) ?: return false
        connect(RemoteTv(id = null, name = host, host = host, port = port))
        return true
    }

    /** Koniec sterowania (albo rezygnacja z łączenia). Telewizor gra dalej. */
    fun disconnect() {
        job?.cancel()
        job = null
        _status.value = RemoteStatus.Off
    }

    fun forget(tv: RemoteTv) {
        scope.launch { tv.id?.let { store.forget(it) } }
    }

    fun enterCode(code: String) {
        val current = _status.value as? RemoteStatus.EnterCode ?: return
        _status.value = current.copy(isChecking = true)
        codes.trySend(code)
    }

    internal fun send(command: RemoteMessage.Command) {
        outgoing?.trySend(command)
    }

    /** Pierwsze połączenie, a po zerwaniu kilka prób powrotu. */
    private suspend fun control(chosen: RemoteTv) {
        var tv = chosen
        var wasConnected = false
        var failures = 0
        while (true) {
            screens.top.first { it != null }
            try {
                attempt(tv, isFirst = !wasConnected) { welcome ->
                    tv = tv.copy(id = welcome.deviceId, name = welcome.name)
                    wasConnected = true
                    failures = 0
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RejectedException) {
                currentCoroutineContext().ensureActive()
                Log.i(TAG, "Telewizor odmówił: ${e.reason}")
                return giveUp(describe(e.reason, tv.name))
            } catch (e: Exception) {
                // Po rozłączeniu przez użytkownika zamknięte gniazdo też zgłasza błąd — to nie zerwanie.
                currentCoroutineContext().ensureActive()
                Log.i(TAG, "Połączenie z telewizorem: ${e.message}")
                val asking = _status.value is RemoteStatus.EnterCode
                if (!wasConnected) {
                    return giveUp(
                        if (asking) "Parowanie przerwane" else "„${tv.name}” nie odpowiada. Otwórz tam Power Radio.",
                    )
                }
            }
            if (++failures > MAX_FAILURES) return giveUp("Utracono połączenie z „${tv.name}”")
            _status.value = RemoteStatus.Connecting(tv.name)
            if (screens.top.value == null) continue
            // Po ponownym uruchomieniu telewizor mógł dostać inny adres.
            val moved = withTimeoutOrNull(RETRY_MS) { found.map { list -> list.firstOrNull { it.id == tv.id } }.first { it != null } }
            if (moved != null) {
                tv = tv.copy(host = moved.host, port = moved.port)
                delay(RETRY_MS / 3)
            }
        }
    }

    private fun giveUp(message: String) {
        _status.value = RemoteStatus.Off
        _messages.tryEmit(message)
    }

    private suspend fun attempt(tv: RemoteTv, isFirst: Boolean, onConnected: (RemoteMessage.Welcome) -> Unit) = withContext(Dispatchers.IO) {
        val socket = Socket()
        closing(socket) {
            socket.connect(InetSocketAddress(tv.host, tv.port), CONNECT_TIMEOUT_MS)
            val link = RemoteLink(socket)
            // Nazwa modelu, a nie nazwa nadana telefonowi — ta często zawiera imię właściciela.
            val welcome = PhoneHandshake(store.ownId(), Build.MODEL, keys(link)).run(link, mayPair = isFirst)
            store.setAddress(welcome.deviceId, welcome.name, tv.host, tv.port)

            val commands = Channel<RemoteMessage.Command>(COMMANDS, BufferOverflow.DROP_OLDEST)
            // Gdy telefon już gra, stacja przenosi się na telewizor.
            val moved = withContext(Dispatchers.Main) {
                onConnected(welcome)
                outgoing = commands
                _status.value = RemoteStatus.Connected(welcome.name, tv = null)
                if (isFirst) local.handOver() else null
            }
            moved?.let { (station, queue) -> commands.trySend(RemoteMessage.Play(station, queue)) }

            launch { for (command in commands) link.send(command) }
            launch {
                while (true) {
                    delay(RemoteLink.PING_MS)
                    link.send(RemoteMessage.Ping)
                }
            }
            launch {
                screens.top.map { it != null }.collectLatest { visible ->
                    if (!visible) {
                        delay(BACKGROUND_MS)
                        link.close()
                    }
                }
            }
            while (true) {
                when (val message = link.read()) {
                    // Na głównym wątku: spóźniony stan nie nadpisze rozłączenia.
                    is RemoteMessage.State -> withContext(Dispatchers.Main) { _status.value = RemoteStatus.Connected(welcome.name, message.tv) }
                    RemoteMessage.NotVisible -> _messages.tryEmit("Najpierw otwórz Power Radio na telewizorze")
                    else -> Unit
                }
            }
        }
    }

    private fun keys(link: RemoteLink) = object : PhoneHandshake.Tvs {
        override suspend fun key(deviceId: String) = store.key(deviceId)
        override suspend fun save(deviceId: String, name: String, key: ByteArray) = store.save(deviceId, name, key)
        override suspend fun forget(deviceId: String) = store.forget(deviceId)

        override suspend fun askCode(tvName: String, attemptsLeft: Int?): String {
            codes.tryReceive() // resztka po poprzednim parowaniu (kanał mieści jeden kod)
            withContext(Dispatchers.Main) { _status.value = RemoteStatus.EnterCode(tvName, attemptsLeft) }
            // Telewizor kończy czekanie zamknięciem połączenia (odrzucenie albo upływ czasu).
            while (!link.isClosedByPeer(waitMs = 50)) withTimeoutOrNull(250) { codes.receive() }?.let { return it }
            throw IOException("Parowanie przerwane na telewizorze")
        }
    }

    private fun describe(reason: RemoteMessage.Reason, name: String) = when (reason) {
        RemoteMessage.Reason.NotPaired -> "„$name” nie zna już tego telefonu. Połącz się od nowa."
        RemoteMessage.Reason.WrongCode -> "Trzy razy zły kod. Spróbuj ponownie za minutę."
        RemoteMessage.Reason.Busy -> "„$name” jest zajęty. Spróbuj za minutę."
        RemoteMessage.Reason.NotVisible -> "Najpierw otwórz Power Radio na „$name”."
        RemoteMessage.Reason.Declined -> "Odrzucono na telewizorze"
    }

    private companion object {
        const val TAG = "PowerRadioRemote"
        const val CONNECT_TIMEOUT_MS = 5_000
        const val RETRY_MS = 3_000L
        const val MAX_FAILURES = 6
        const val BACKGROUND_MS = 60_000L
        const val COMMANDS = 32
    }
}
