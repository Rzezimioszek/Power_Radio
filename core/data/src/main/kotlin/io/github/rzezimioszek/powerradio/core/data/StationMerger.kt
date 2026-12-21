package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.model.Station

internal object StationMerger {
    /**
     * Odrzuca z katalogu Radio Browser stacje, które są już na liście kuratorowanej (ta sama nazwa
     * lub ten sam strumień), oraz duplikaty wewnątrz katalogu — zostaje pierwszy, czyli najpopularniejszy.
     */
    fun discoverWithoutDuplicates(curated: List<Station>, discovered: List<Station>): List<Station> {
        val seenNames = curated.mapTo(HashSet()) { StationText.identityKey(it.name) }
        val seenStreams = curated.flatMapTo(HashSet()) { s -> s.streams.map { StationText.streamKey(it.url) } }
        return discovered.filter { station ->
            val name = StationText.identityKey(station.name)
            val streams = station.streams.map { StationText.streamKey(it.url) }
            val duplicate = name.isEmpty() || name in seenNames || streams.any { it in seenStreams }
            if (!duplicate) {
                seenNames += name
                seenStreams += streams
            }
            !duplicate
        }
    }
}
