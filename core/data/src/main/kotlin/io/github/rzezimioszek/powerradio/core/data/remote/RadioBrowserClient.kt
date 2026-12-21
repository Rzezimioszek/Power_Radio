package io.github.rzezimioszek.powerradio.core.data.remote

import android.util.Log
import io.github.rzezimioszek.powerradio.core.data.StationCatalogParser
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationSource
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.model.StreamFormat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Klient https://www.radio-browser.info — otwartego katalogu stacji.
 * Zgodnie z dokumentacją: lista serwerów z all.api…, losowy wybór, czytelny User-Agent,
 * zgłaszanie odsłuchów przez /json/url/{uuid}.
 */
@Singleton
class RadioBrowserClient @Inject constructor(private val http: HttpJson) {

    private var servers: List<String>? = null

    suspend fun polishStations(limit: Int = 1000): List<Station> {
        val path = "/json/stations/bycountrycodeexact/PL?hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        val body = withServer { http.get("https://$it$path").body } ?: return emptyList()
        return json.decodeFromString<List<RbStation>>(body).mapNotNull { it.toStation() }
    }

    /** Zwiększa licznik popularności stacji w katalogu (dobra praktyka wobec projektu). */
    suspend fun countClick(uuid: String) {
        withServer { http.get("https://$it/json/url/$uuid") }
    }

    private suspend fun <T> withServer(block: suspend (String) -> T): T {
        var lastError: Exception? = null
        for (server in servers()) {
            try {
                return block(server)
            } catch (e: IOException) {
                Log.w(TAG, "Serwer $server niedostępny", e)
                lastError = e
            }
        }
        throw lastError ?: IOException("Brak serwerów Radio Browser")
    }

    private suspend fun servers(): List<String> {
        servers?.let { return it }
        val discovered = try {
            http.get("https://all.api.radio-browser.info/json/servers").body
                ?.let { json.decodeFromString<List<RbServer>>(it) }
                ?.map { it.name }
                ?.distinct()
                .orEmpty()
        } catch (e: IOException) {
            Log.w(TAG, "Nie udało się pobrać listy serwerów", e)
            emptyList()
        }
        return (discovered.shuffled() + FALLBACK_SERVERS).distinct().also { servers = it }
    }

    @Serializable
    private data class RbServer(val name: String)

    @Serializable
    private data class RbStation(
        @SerialName("stationuuid") val uuid: String,
        val name: String,
        @SerialName("url_resolved") val url: String,
        val homepage: String = "",
        val favicon: String = "",
        val tags: String = "",
        val state: String = "",
        val codec: String = "",
        val bitrate: Int = 0,
        val hls: Int = 0,
    ) {
        fun toStation(): Station? {
            val cleanName = name.trim().replace(Regex("\\s+"), " ")
            if (cleanName.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) return null
            return Station(
                id = StationCatalogParser.RADIO_BROWSER_PREFIX + uuid,
                name = cleanName,
                genres = tags.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() && it !in NonGenreTags }.take(3),
                city = state.trim().ifEmpty { null },
                homepage = homepage.trim().ifEmpty { null },
                logo = favicon.trim().takeIf { it.startsWith("https://") },
                streams = listOf(
                    Stream(
                        url = url,
                        codec = codec.ifBlank { null },
                        bitrate = bitrate.takeIf { it > 0 },
                        format = if (hls == 1) StreamFormat.Hls else StreamFormat.Auto,
                    ),
                ),
                source = StationSource.RadioBrowser,
            )
        }
    }

    private companion object {
        const val TAG = "RadioBrowser"
        val FALLBACK_SERVERS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "de2.api.radio-browser.info")
        val json get() = StationCatalogParser.json
    }
}

/** Tagi Radio Browser, które nie są gatunkiem (kraj, region, ogólniki) — nie pokazujemy ich. */
private val NonGenreTags = setOf(
    "poland", "polish", "polska", "pl", "central-europe", "europe", "eastern europe",
    "music", "misc", "radio", "fm", "internet radio", "polskieradio",
)
