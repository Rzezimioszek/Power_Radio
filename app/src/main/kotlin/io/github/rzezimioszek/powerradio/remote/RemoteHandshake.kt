package io.github.rzezimioszek.powerradio.remote

import io.github.rzezimioszek.powerradio.remote.RemoteMessage.Reason
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Klucz pary telefon–telewizor powstaje z wymiany Diffiego-Hellmana, więc nigdy nie jest przesyłany,
 * a kod z ekranu telewizora potwierdza, że po drugiej stronie jest właściwy telefon. Przy kolejnych
 * połączeniach obie strony dowodzą znajomości klucza odpowiedzią na losowe wyzwanie.
 */
internal object RemoteCrypto {
    private val random = SecureRandom()

    fun nonce(): String = ByteArray(16).also(random::nextBytes).encode()

    fun code(): String = "%06d".format(java.util.Locale.ROOT, random.nextInt(1_000_000))

    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    fun publicKey(pair: KeyPair): String = pair.public.encoded.encode()

    /** Wspólny klucz sesji parowania; zależy od obu kluczy publicznych. */
    fun agree(own: KeyPair, other: String, clientKey: String, tvKey: String): ByteArray = try {
        val peer = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(other.decode()))
        val secret = KeyAgreement.getInstance("ECDH").run {
            init(own.private)
            doPhase(peer, true)
            generateSecret()
        }
        proof(secret, "PowerRadio pairing", clientKey, tvKey).decode()
    } catch (e: GeneralSecurityException) {
        throw IOException("Zły klucz", e)
    }

    /** Skrót HMAC z oddzielonych części. */
    fun proof(key: ByteArray, vararg parts: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach {
            val bytes = it.encodeToByteArray()
            update(byteArrayOf((bytes.size shr 8).toByte(), bytes.size.toByte()))
            update(bytes)
        }
        doFinal().encode()
    }

    fun matches(expected: String, actual: String) = MessageDigest.isEqual(expected.encodeToByteArray(), actual.encodeToByteArray())

    fun ByteArray.encode(): String = Base64.getEncoder().encodeToString(this)

    fun String.decode(): ByteArray = try {
        Base64.getDecoder().decode(this)
    } catch (e: IllegalArgumentException) {
        throw IOException("Zły zapis Base64", e)
    }
}

/** Ogranicza parowanie: jedno naraz, a po serii błędnych kodów lub próśb przerwa. */
internal class PairingGate(private val now: () -> Long) {
    private var busy = false
    private var lockedUntil = Long.MIN_VALUE
    private val requests = ArrayDeque<Long>()

    @Synchronized
    fun enter(): Boolean {
        val time = now()
        while (requests.isNotEmpty() && time - requests.first() > WINDOW_MS) requests.removeFirst()
        if (busy || time < lockedUntil || requests.size >= MAX_REQUESTS) return false
        requests.addLast(time)
        busy = true
        return true
    }

    @Synchronized
    fun leave(failed: Boolean) {
        busy = false
        if (failed) lockedUntil = now() + LOCK_MS
    }

    private companion object {
        const val WINDOW_MS = 60_000L
        const val LOCK_MS = 60_000L
        const val MAX_REQUESTS = 5
    }
}

/** Strona telewizora: sprawdza telefon albo go paruje. */
internal class TvHandshake(
    private val deviceId: String,
    private val name: String,
    private val gate: PairingGate,
    private val phones: Phones,
) {
    interface Phones {
        suspend fun key(clientId: String): ByteArray?
        suspend fun save(clientId: String, name: String, key: ByteArray)

        /** Pokazuje kod na ekranie; false, gdy aplikacja nie jest widoczna. */
        suspend fun showCode(phone: String, code: String): Boolean
        suspend fun hideCode()
    }

    /** Wraca po uwierzytelnieniu; w każdym innym przypadku rzuca [IOException]. */
    suspend fun run(link: RemoteLink) {
        val hello = link.read() as? RemoteMessage.Hello ?: throw IOException("Brak powitania")
        if (hello.clientId.length !in 8..64) throw IOException("Zły identyfikator")
        val nonce = RemoteCrypto.nonce()
        val key = phones.key(hello.clientId)
        link.send(RemoteMessage.Welcome(deviceId, name, nonce, paired = key != null))
        when (val next = link.read()) {
            is RemoteMessage.Auth -> {
                if (key == null || !RemoteCrypto.matches(RemoteCrypto.proof(key, "phone", hello.nonce, nonce, hello.clientId), next.proof)) {
                    link.reject(Reason.NotPaired)
                }
                link.send(RemoteMessage.Accepted(RemoteCrypto.proof(key, "tv", hello.nonce, nonce, deviceId)))
            }
            is RemoteMessage.PairRequest -> pair(link, hello, next)
            else -> throw IOException("Nieoczekiwany komunikat")
        }
        link.trusted = true
    }

    private suspend fun pair(link: RemoteLink, hello: RemoteMessage.Hello, request: RemoteMessage.PairRequest) {
        if (!gate.enter()) link.reject(Reason.Busy)
        var failed = false
        try {
            val pair = RemoteCrypto.keyPair()
            val own = RemoteCrypto.publicKey(pair)
            val session = RemoteCrypto.agree(pair, request.publicKey, clientKey = request.publicKey, tvKey = own)
            val code = RemoteCrypto.code()
            if (!phones.showCode(cleanName(hello.name), code)) link.reject(Reason.NotVisible)
            link.send(RemoteMessage.PairChallenge(own))
            link.setTimeout(CODE_TIMEOUT_MS)
            var left = ATTEMPTS
            while (true) {
                val answer = link.read() as? RemoteMessage.PairProof ?: throw IOException("Nieoczekiwany komunikat")
                if (RemoteCrypto.matches(RemoteCrypto.proof(session, "code", code), answer.proof)) break
                left--
                if (left == 0) {
                    failed = true
                    link.reject(Reason.WrongCode)
                }
                link.send(RemoteMessage.PairWrong(left))
            }
            link.setTimeout(RemoteLink.TIMEOUT_MS)
            phones.save(hello.clientId, cleanName(hello.name), longTermKey(session))
            link.send(RemoteMessage.Accepted(RemoteCrypto.proof(session, "paired", code)))
        } finally {
            gate.leave(failed)
            phones.hideCode()
        }
    }

    private fun RemoteLink.reject(reason: Reason): Nothing {
        send(RemoteMessage.Rejected(reason))
        throw RejectedException(reason)
    }

    companion object {
        const val ATTEMPTS = 3
        const val CODE_TIMEOUT_MS = 120_000
    }
}

internal class RejectedException(val reason: Reason) : IOException("Odrzucono: $reason")

internal fun longTermKey(session: ByteArray): ByteArray = with(RemoteCrypto) { proof(session, "long-term").decode() }

/** Nazwa urządzenia z sieci trafia na ekran: jedna linia, rozsądna długość. */
internal fun cleanName(name: String): String =
    name.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.trim().take(40).ifEmpty { "Urządzenie" }

/** Strona telefonu. */
internal class PhoneHandshake(private val clientId: String, private val name: String, private val tvs: Tvs) {

    interface Tvs {
        suspend fun key(deviceId: String): ByteArray?
        suspend fun save(deviceId: String, name: String, key: ByteArray)
        suspend fun forget(deviceId: String)

        /** Prosi użytkownika o kod z telewizora; [attemptsLeft] jest null przy pierwszym pytaniu. */
        suspend fun askCode(tvName: String, attemptsLeft: Int?): String
    }

    /** [mayPair] jest false przy samoczynnym powrocie: kod na telewizorze wywołuje tylko użytkownik. */
    suspend fun run(link: RemoteLink, mayPair: Boolean = true): RemoteMessage.Welcome {
        val nonce = RemoteCrypto.nonce()
        link.send(RemoteMessage.Hello(clientId, name, nonce))
        val welcome = (link.read() as? RemoteMessage.Welcome ?: throw IOException("To nie jest Power Radio"))
            .let { it.copy(name = cleanName(it.name)) }
        val key = tvs.key(welcome.deviceId)
        if (key != null && welcome.paired) {
            link.send(RemoteMessage.Auth(RemoteCrypto.proof(key, "phone", nonce, welcome.nonce, clientId)))
            when (val answer = link.read()) {
                is RemoteMessage.Accepted -> check(RemoteCrypto.proof(key, "tv", nonce, welcome.nonce, welcome.deviceId), answer)
                is RemoteMessage.Rejected -> {
                    if (answer.reason == Reason.NotPaired) tvs.forget(welcome.deviceId)
                    throw RejectedException(answer.reason)
                }
                else -> throw IOException("Nieoczekiwany komunikat")
            }
        } else {
            if (!mayPair) {
                tvs.forget(welcome.deviceId)
                throw RejectedException(Reason.NotPaired)
            }
            pair(link, welcome)
        }
        link.trusted = true
        return welcome
    }

    private suspend fun pair(link: RemoteLink, welcome: RemoteMessage.Welcome) {
        val pair = RemoteCrypto.keyPair()
        val own = RemoteCrypto.publicKey(pair)
        link.send(RemoteMessage.PairRequest(own))
        val challenge = when (val answer = link.read()) {
            is RemoteMessage.PairChallenge -> answer
            is RemoteMessage.Rejected -> throw RejectedException(answer.reason)
            else -> throw IOException("Nieoczekiwany komunikat")
        }
        val session = RemoteCrypto.agree(pair, challenge.publicKey, clientKey = own, tvKey = challenge.publicKey)
        var left: Int? = null
        while (true) {
            val code = tvs.askCode(welcome.name, left)
            link.send(RemoteMessage.PairProof(RemoteCrypto.proof(session, "code", code)))
            when (val answer = link.read()) {
                is RemoteMessage.PairWrong -> left = answer.attemptsLeft
                is RemoteMessage.Accepted -> {
                    check(RemoteCrypto.proof(session, "paired", code), answer)
                    tvs.save(welcome.deviceId, welcome.name, longTermKey(session))
                    return
                }
                is RemoteMessage.Rejected -> throw RejectedException(answer.reason)
                else -> throw IOException("Nieoczekiwany komunikat")
            }
        }
    }

    private fun check(expected: String, answer: RemoteMessage.Accepted) {
        if (!RemoteCrypto.matches(expected, answer.proof)) throw IOException("Telewizor nie potwierdził klucza")
    }
}
