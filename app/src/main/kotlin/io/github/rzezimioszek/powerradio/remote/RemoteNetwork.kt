package io.github.rzezimioszek.powerradio.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.coroutines.resume

private const val TAG = "PowerRadioRemote"
private const val SERVICE_TYPE = "_powerradio._tcp"
private const val ID = "id"

/** Port próbowany jako pierwszy, żeby wpisany ręcznie adres telewizora się nie zmieniał. */
internal const val DEFAULT_PORT = 47_357

/** Telewizor znaleziony w sieci domowej. */
internal data class FoundTv(val id: String, val name: String, val host: String, val port: Int)

/** Zamyka [resource] po zakończeniu albo anulowaniu — tylko tak da się przerwać blokujący odczyt z gniazda. */
internal suspend fun <T> closing(resource: Closeable, block: suspend CoroutineScope.() -> T): T = coroutineScope {
    val guard = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            runCatching { resource.close() }
        }
    }
    try {
        block()
    } finally {
        guard.cancel()
    }
}

/** Ogłasza telewizor w sieci, dopóki trwa wywołanie. */
internal suspend fun advertise(context: Context, id: String, name: String, port: Int) {
    val nsd = context.getSystemService(NsdManager::class.java) ?: return
    val info = NsdServiceInfo().apply {
        serviceName = "Power Radio $name"
        serviceType = SERVICE_TYPE
        this.port = port
        setAttribute(ID, id)
        setAttribute("name", name)
    }
    val listener = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { Log.w(TAG, "Nie ogłoszono w sieci: $error") }
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }
    nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    try {
        awaitCancellation()
    } finally {
        runCatching { nsd.unregisterService(listener) }
    }
}

/** Telewizory widoczne w sieci; szuka, dopóki ktoś zbiera ten strumień. */
internal fun discoverTvs(context: Context): Flow<List<FoundTv>> = callbackFlow {
    val nsd = context.getSystemService(NsdManager::class.java)
    if (nsd == null) {
        trySend(emptyList())
        awaitClose()
        return@callbackFlow
    }
    val found = LinkedHashMap<String, FoundTv>() // po nazwie usługi
    val events = Channel<Pair<NsdServiceInfo, Boolean>>(Channel.UNLIMITED)
    val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) { events.trySend(info to true) }
        override fun onServiceLost(info: NsdServiceInfo) { events.trySend(info to false) }
        override fun onStartDiscoveryFailed(type: String, error: Int) { Log.w(TAG, "Wyszukiwanie nie ruszyło: $error") }
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
    }
    nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    launch {
        // Po kolei: starsze Androidy potrafią rozwiązywać tylko jeden adres naraz.
        for ((info, appeared) in events) {
            if (appeared) nsd.resolve(info)?.let { found[info.serviceName] = it } else found.remove(info.serviceName)
            send(found.values.distinctBy { it.id })
        }
    }
    awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
}

@Suppress("DEPRECATION") // następca (registerServiceInfoCallback) wymaga Androida 14
private suspend fun NsdManager.resolve(info: NsdServiceInfo): FoundTv? = suspendCancellableCoroutine { continuation ->
    resolveService(info, object : NsdManager.ResolveListener {
        override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done(null)

        override fun onServiceResolved(info: NsdServiceInfo) {
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.hostAddresses else listOfNotNull(info.host)
            val address = addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
            val id = info.attributes[ID]?.decodeToString()
            done(
                if (address == null || id == null) {
                    null
                } else {
                    val name = info.attributes["name"]?.decodeToString() ?: info.serviceName
                    FoundTv(id, cleanName(name), address.hostAddress.orEmpty(), info.port)
                },
            )
        }

        private fun done(tv: FoundTv?) {
            if (continuation.isActive) continuation.resume(tv)
        }
    })
}

/** Adres telewizora w sieci domowej, do wpisania ręcznie w telefonie. */
internal fun localAddress(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        ?.let(InetAddress::getHostAddress)
}.getOrNull()

/** „192.168.1.20” albo „192.168.1.20:47357”; null, gdy to nie jest adres. */
internal fun parseAddress(text: String): Pair<String, Int>? {
    val parts = text.trim().split(':')
    val host = parts[0].takeIf { it.matches(Regex("[A-Za-z0-9.-]{1,253}")) } ?: return null
    val port = when (parts.size) {
        1 -> DEFAULT_PORT
        2 -> parts[1].toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null
        else -> return null
    }
    return host to port
}
