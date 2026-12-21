package io.github.rzezimioszek.powerradio.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** Minimalny klient HTTP do pobierania JSON-ów (dwa endpointy nie uzasadniają osobnej biblioteki). */
@Singleton
class HttpJson @Inject constructor() {

    data class Response(val code: Int, val body: String?, val etag: String?)

    suspend fun get(url: String, etag: String? = null): Response = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            etag?.let { connection.setRequestProperty("If-None-Match", it) }
            val code = connection.responseCode
            val body = when (code) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { it.readText() }
                HttpURLConnection.HTTP_NOT_MODIFIED -> null
                else -> throw IOException("HTTP $code dla $url")
            }
            Response(code, body, connection.getHeaderField("ETag"))
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** Radio Browser prosi o rozpoznawalny User-Agent. */
        const val USER_AGENT = "PowerRadio/1 (Android)"
    }
}
