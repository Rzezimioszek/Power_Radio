package io.github.rzezimioszek.powerradio.remote

import io.github.rzezimioszek.powerradio.core.model.Cover
import io.github.rzezimioszek.powerradio.core.model.EqualizerState
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Track
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualEffect
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Sterowanie telewizorem z telefonu w sieci domowej: komunikaty JSON przez zwykłe połączenie TCP,
 * bez serwerów pośrednich. Kolejność: Hello → Welcome → (parowanie kodem albo Auth) → polecenia i stan.
 * Zmiany w protokole muszą być zgodne wstecz: nieznane pola i komunikaty są pomijane.
 */
@Serializable
internal sealed interface RemoteMessage {

    // --- Powitanie i parowanie ---

    @Serializable @SerialName("hello")
    data class Hello(val clientId: String, val name: String, val nonce: String) : RemoteMessage

    @Serializable @SerialName("welcome")
    data class Welcome(val deviceId: String, val name: String, val nonce: String, val paired: Boolean) : RemoteMessage

    @Serializable @SerialName("pair")
    data class PairRequest(val publicKey: String) : RemoteMessage

    /** Telewizor pokazuje kod na ekranie i czeka na [PairProof]. */
    @Serializable @SerialName("pair_challenge")
    data class PairChallenge(val publicKey: String) : RemoteMessage

    @Serializable @SerialName("pair_proof")
    data class PairProof(val proof: String) : RemoteMessage

    @Serializable @SerialName("pair_wrong")
    data class PairWrong(val attemptsLeft: Int) : RemoteMessage

    @Serializable @SerialName("auth")
    data class Auth(val proof: String) : RemoteMessage

    /** Odpowiedź na [Auth] i [PairProof]: telewizor też dowodzi, że zna klucz. */
    @Serializable @SerialName("accepted")
    data class Accepted(val proof: String) : RemoteMessage

    @Serializable @SerialName("rejected")
    data class Rejected(val reason: Reason) : RemoteMessage

    // --- Oba kierunki ---

    /** Podtrzymanie; brak czegokolwiek przez [RemoteLink.TIMEOUT_MS] oznacza zerwane połączenie. */
    @Serializable @SerialName("ping")
    data object Ping : RemoteMessage

    // --- Telewizor → telefon ---

    @Serializable @SerialName("state")
    data class State(val tv: TvState) : RemoteMessage

    /** Polecenia nie dało się wykonać, bo aplikacja na telewizorze nie jest otwarta. */
    @Serializable @SerialName("not_visible")
    data object NotVisible : RemoteMessage

    // --- Telefon → telewizor ---

    @Serializable
    sealed interface Command : RemoteMessage

    /** Pełne dane stacji, bo telewizor może nie mieć jej w swoim katalogu (np. inny kraj). */
    @Serializable @SerialName("play")
    data class Play(val station: Station, val queue: List<Station>) : Command

    @Serializable @SerialName("toggle")
    data object TogglePlayPause : Command

    @Serializable @SerialName("next")
    data object Next : Command

    @Serializable @SerialName("previous")
    data object Previous : Command

    @Serializable @SerialName("sleep_timer")
    data class SleepTimer(val minutes: Int) : Command

    @Serializable @SerialName("volume")
    data class Volume(val percent: Int) : Command

    @Serializable @SerialName("volume_step")
    data class VolumeStep(val up: Boolean) : Command

    /** Okładka, logo, słupki albo fala w odtwarzaczu telewizora. */
    @Serializable @SerialName("visual")
    data class Visual(val mode: VisualMode) : Command

    /** Wizualizacja na pełnym ekranie. */
    @Serializable @SerialName("effect")
    data class Effect(val effect: VisualEffect) : Command

    @Serializable @SerialName("screen")
    data class Screen(val screen: TvScreen) : Command

    @Serializable @SerialName("equalizer")
    data class SetEqualizer(val stationId: String?, val state: EqualizerState) : Command

    @Serializable
    enum class Reason { NotPaired, WrongCode, Busy, NotVisible, Declined }
}

/** Co widać na telewizorze. */
@Serializable
enum class TvScreen { Main, Ambient, Black, Visualizer, Hidden }

/** Wszystko, czego telefon potrzebuje, żeby pokazać odtwarzacz telewizora. */
@Serializable
data class TvState(
    val station: Station? = null,
    val track: Track? = null,
    val cover: Cover? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val error: String? = null,
    /** Czas pozostały, a nie godzina — zegary urządzeń mogą się różnić. */
    val sleepTimerLeftMs: Long? = null,
    /** null, gdy telewizor nie pozwala ustawić głośności wprost (działają wtedy tylko kroki +/−). */
    val volume: Int? = null,
    val visual: VisualMode = VisualMode.Cover,
    val still: VisualMode = VisualMode.Cover,
    val effect: VisualEffect = VisualEffect.Nebula,
    val screen: TvScreen = TvScreen.Main,
    val equalizer: EqualizerState = EqualizerState(),
)

/** Komunikaty w ramkach: długość (4 bajty) i JSON. Metody blokują — wołać z wątku wejścia-wyjścia. */
internal class RemoteLink(private val socket: Socket) : Closeable {

    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

    /** Do czasu uwierzytelnienia przyjmujemy tylko krótkie komunikaty. */
    var trusted = false

    init {
        socket.tcpNoDelay = true
        setTimeout(TIMEOUT_MS)
    }

    fun setTimeout(ms: Int) {
        socket.soTimeout = ms
    }

    fun send(message: RemoteMessage) {
        val bytes = json.encodeToString(RemoteMessage.serializer(), message).encodeToByteArray()
        synchronized(output) {
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    /** Następny zrozumiały komunikat; nieznane (z nowszej wersji) pomija. */
    fun read(): RemoteMessage {
        while (true) {
            val size = input.readInt()
            if (size !in 1..(if (trusted) MAX_FRAME else MAX_UNTRUSTED_FRAME)) throw IOException("Zła długość ramki: $size")
            val bytes = ByteArray(size).also(input::readFully)
            try {
                return json.decodeFromString(RemoteMessage.serializer(), bytes.decodeToString())
            } catch (e: IllegalArgumentException) { // także SerializationException
                if (!trusted) throw IOException("Niezrozumiały komunikat", e)
            }
        }
    }

    /** Czy druga strona zamknęła połączenie; czeka na to najwyżej [waitMs] i niczego nie odbiera. */
    fun isClosedByPeer(waitMs: Int): Boolean {
        val before = socket.soTimeout
        socket.soTimeout = waitMs
        input.mark(1)
        return try {
            input.read() == -1
        } catch (_: SocketTimeoutException) {
            false
        } finally {
            if (!socket.isClosed) {
                input.reset()
                socket.soTimeout = before
            }
        }
    }

    override fun close() = socket.close()

    companion object {
        const val PING_MS = 5_000L
        const val TIMEOUT_MS = 15_000
        const val MAX_FRAME = 512 * 1024
        const val MAX_UNTRUSTED_FRAME = 4 * 1024

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            classDiscriminator = "t"
        }
    }
}
