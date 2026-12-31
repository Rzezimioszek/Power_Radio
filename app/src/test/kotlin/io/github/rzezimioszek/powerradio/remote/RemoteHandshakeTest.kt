package io.github.rzezimioszek.powerradio.remote

import io.github.rzezimioszek.powerradio.core.model.EqualizerPreset
import io.github.rzezimioszek.powerradio.core.model.EqualizerState
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** Prawdziwe gniazda na pętli zwrotnej: parowanie, ponowne połączenie i odmowy. */
class RemoteHandshakeTest {

    private var time = 0L
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())

    private val phoneKeys = HashMap<String, ByteArray>()
    private val tvKeys = HashMap<String, ByteArray>()
    private var shownCode: String? = null
    private var codesShown = 0
    private var visible = true

    private val gate = PairingGate { time }
    private val tv = TvHandshake("telewizor-1", "Salon", gate, object : TvHandshake.Phones {
        override suspend fun key(clientId: String) = phoneKeys[clientId]
        override suspend fun save(clientId: String, name: String, key: ByteArray) { phoneKeys[clientId] = key }
        override suspend fun showCode(phone: String, code: String): Boolean {
            shownCode = code
            codesShown++
            return visible
        }
        override suspend fun hideCode() { shownCode = null }
    })

    private fun phone(code: (Int?) -> String = { shownCode!! }) = PhoneHandshake("telefon-1", "Pixel", object : PhoneHandshake.Tvs {
        override suspend fun key(deviceId: String) = tvKeys[deviceId]
        override suspend fun save(deviceId: String, name: String, key: ByteArray) { tvKeys[deviceId] = key }
        override suspend fun forget(deviceId: String) { tvKeys.remove(deviceId) }
        override suspend fun askCode(tvName: String, attemptsLeft: Int?) = code(attemptsLeft)
    })

    private fun wrong() = if (shownCode == "000000") "000001" else "000000"

    /** Zwraca wynik strony telefonu i telewizora. */
    private fun connect(phone: PhoneHandshake, mayPair: Boolean = true): Pair<Result<*>, Result<*>> = runBlocking(Dispatchers.IO) {
        val tvSide = async { runCatching { RemoteLink(server.accept()).use { tv.run(it) } } }
        val phoneSide = runCatching { RemoteLink(Socket(server.inetAddress, server.localPort)).use { phone.run(it, mayPair) } }
        phoneSide to tvSide.await()
    }

    private fun reason(result: Result<*>) = (result.exceptionOrNull() as? RejectedException)?.reason

    @After fun close() = server.close()

    @Test
    fun `parowanie kodem a potem polaczenie bez kodu`() {
        val (first, onTv) = connect(phone())
        assertTrue(first.toString(), first.isSuccess && onTv.isSuccess)
        assertArrayEquals(tvKeys["telewizor-1"], phoneKeys["telefon-1"])
        assertNull("Kod znika z ekranu", shownCode)

        val (second, _) = connect(phone { error("Nie powinno pytać o kod") })
        assertTrue(second.toString(), second.isSuccess)
        assertEquals(1, codesShown)
    }

    @Test
    fun `pomylka w kodzie daje kolejna probe`() {
        val (result, _) = connect(phone { left -> if (left == null) wrong() else shownCode!! })
        assertTrue(result.toString(), result.isSuccess)
    }

    @Test
    fun `trzy zle kody blokuja parowanie na minute`() {
        val (result, _) = connect(phone { wrong() })
        assertEquals(RemoteMessage.Reason.WrongCode, reason(result))
        assertTrue(phoneKeys.isEmpty() && tvKeys.isEmpty())
        assertEquals(RemoteMessage.Reason.Busy, reason(connect(phone()).first))
        time += 61_000
        assertTrue(connect(phone()).first.isSuccess)
    }

    @Test
    fun `telefon usuniety z telewizora paruje sie od nowa`() {
        connect(phone())
        phoneKeys.clear()
        assertTrue(connect(phone()).first.isSuccess)
        assertEquals(2, codesShown)
    }

    @Test
    fun `samoczynny powrot nie wywoluje kodu na telewizorze`() {
        connect(phone())
        phoneKeys.clear()
        assertEquals(RemoteMessage.Reason.NotPaired, reason(connect(phone(), mayPair = false).first))
        assertEquals(1, codesShown)
    }

    @Test
    fun `obcy klucz jest odrzucany`() {
        connect(phone())
        tvKeys["telewizor-1"] = ByteArray(32)
        val (result, onTv) = connect(phone())
        assertEquals(RemoteMessage.Reason.NotPaired, reason(result))
        assertTrue(onTv.isFailure)
        assertTrue("Telefon zapomina nieważny klucz", tvKeys.isEmpty())
    }

    @Test
    fun `bez widocznej aplikacji nie ma parowania`() {
        visible = false
        assertEquals(RemoteMessage.Reason.NotVisible, reason(connect(phone()).first))
    }

    @Test
    fun `polecenie bez uwierzytelnienia zrywa polaczenie`() = runBlocking(Dispatchers.IO) {
        val onTv = async { runCatching { RemoteLink(server.accept()).use { tv.run(it) } } }
        RemoteLink(Socket(server.inetAddress, server.localPort)).use { it.send(RemoteMessage.Next) }
        assertTrue(onTv.await().exceptionOrNull() is IOException)
    }

    @Test
    fun `za dlugi komunikat przed uwierzytelnieniem zrywa polaczenie`() = runBlocking(Dispatchers.IO) {
        val onTv = async { runCatching { RemoteLink(server.accept()).use { tv.run(it) } } }
        Socket(server.inetAddress, server.localPort).use { DataOutputStream(it.getOutputStream()).writeInt(100_000_000) }
        assertTrue(onTv.await().exceptionOrNull() is IOException)
    }

    @Test
    fun `czeste prosby o kod sa ograniczone`() {
        repeat(5) { assertTrue(gate.enter()); gate.leave(failed = false) }
        assertFalse(gate.enter())
        time += 61_000
        assertTrue(gate.enter())
        assertFalse("Jedno parowanie naraz", gate.enter())
    }

    @Test
    fun `komunikaty przechodza przez polaczenie bez strat`() = runBlocking(Dispatchers.IO) {
        val stations = List(51) { Station("s$it", "Stacja $it — żółć", streams = listOf(Stream("https://a/$it"))) }
        val messages = listOf(
            RemoteMessage.Play(stations[3], stations),
            RemoteMessage.Effect(VisualEffect.Aurora),
            RemoteMessage.SetEqualizer("s1", EqualizerState(enabled = true, own = EqualizerPreset.Rock.curve)),
            RemoteMessage.State(TvState(station = stations[0], isPlaying = true, volume = 40, screen = TvScreen.Visualizer)),
        )
        val received = async {
            RemoteLink(server.accept()).use { link -> link.trusted = true; List(messages.size) { link.read() } }
        }
        val socket = Socket(server.inetAddress, server.localPort)
        // Komunikat z nowszej wersji ma zostać pominięty.
        val unknown = """{"t":"z_przyszlosci","x":1}""".encodeToByteArray()
        DataOutputStream(socket.getOutputStream()).run { writeInt(unknown.size); write(unknown); flush() }
        RemoteLink(socket).use { link -> messages.forEach(link::send); assertEquals(messages, received.await()) }
    }

    @Test
    fun `zamkniecie przez telewizor widac bez gubienia danych`() = runBlocking(Dispatchers.IO) {
        val link = RemoteLink(Socket(server.inetAddress, server.localPort))
        val other = RemoteLink(server.accept())
        assertFalse(link.isClosedByPeer(20))
        other.send(RemoteMessage.PairWrong(2))
        assertFalse(link.isClosedByPeer(500))
        assertEquals(RemoteMessage.PairWrong(2), link.read())
        other.close()
        assertTrue(link.isClosedByPeer(500))
        link.close()
    }

    @Test
    fun `nazwa z sieci jest oczyszczana`() {
        assertEquals("Salon TV", cleanName("\nSalon\u202E TV\u0000"))
        assertEquals("Urządzenie", cleanName("  "))
        assertEquals(40, cleanName("x".repeat(500)).length)
    }
}
