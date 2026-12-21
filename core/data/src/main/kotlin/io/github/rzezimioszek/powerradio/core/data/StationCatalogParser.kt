package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.model.StationCatalog
import kotlinx.serialization.json.Json

object StationCatalogParser {
    internal val json = Json {
        ignoreUnknownKeys = true // nowsze wersje pliku mogą mieć dodatkowe pola
    }

    fun parse(text: String): StationCatalog {
        val catalog = json.decodeFromString<StationCatalog>(text)
        val duplicates = catalog.stations.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Powtórzone identyfikatory stacji: $duplicates" }
        require(catalog.stations.none { it.id.startsWith(RADIO_BROWSER_PREFIX) }) { "Prefiks $RADIO_BROWSER_PREFIX jest zarezerwowany" }
        return catalog
    }

    internal const val RADIO_BROWSER_PREFIX = "rb:"
}
