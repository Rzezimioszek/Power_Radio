package io.github.rzezimioszek.powerradio.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Katalog stacji w formacie pliku `stations.json` (lista kuratorowana). */
@Serializable
data class StationCatalog(
    val version: Int,
    val updated: String,
    val stations: List<Station>,
)

@Serializable
data class Station(
    /** Stabilny identyfikator, np. "radio357". Służy też jako mediaId w Media3. */
    val id: String,
    val name: String,
    val group: String? = null,
    val genres: List<String> = emptyList(),
    val city: String? = null,
    /** Kod kraju stacji zagranicznej (np. „DE”); null = Polska. */
    val country: String? = null,
    val homepage: String? = null,
    val logo: String? = null,
    /** Adresy w kolejności preferencji; kolejne służą jako zapas przy awarii strumienia. */
    val streams: List<Stream>,
    /** Skąd pochodzi wpis. W pliku `stations.json` pomijane (domyślnie lista kuratorowana). */
    val source: StationSource = StationSource.Curated,
) {
    init {
        require(streams.isNotEmpty()) { "Stacja $id nie ma żadnego strumienia" }
    }
}

@Serializable
data class Stream(
    val url: String,
    val codec: String? = null,
    val bitrate: Int? = null,
    val format: StreamFormat = StreamFormat.Auto,
)

@Serializable
enum class StreamFormat {
    /** Icecast/Shoutcast (MP3, AAC) lub inny format rozpoznawany po adresie i nagłówkach. */
    @SerialName("auto") Auto,

    /** HTTP Live Streaming (.m3u8). */
    @SerialName("hls") Hls,
}

@Serializable
enum class StationSource {
    /** Ręcznie sprawdzona lista `stations.json` (wbudowana + aktualizowana zdalnie). */
    @SerialName("curated") Curated,

    /** Katalog społecznościowy radio-browser.info. */
    @SerialName("radio_browser") RadioBrowser,

    /** Stacja dodana przez użytkownika z własnym adresem (etap późniejszy). */
    @SerialName("user") User,
}
