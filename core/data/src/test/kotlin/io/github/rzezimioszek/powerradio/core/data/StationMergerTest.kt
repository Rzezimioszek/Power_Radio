package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationSource
import io.github.rzezimioszek.powerradio.core.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Test

class StationMergerTest {

    private fun station(id: String, name: String, url: String, source: StationSource = StationSource.RadioBrowser) =
        Station(id, name, streams = listOf(Stream(url)), source = source)

    private val curated = listOf(
        station("rmffm", "RMF FM", "https://rs6-krk2.rmfstream.pl/rmf_fm", StationSource.Curated),
        station("pr3", "Polskie Radio Trójka", "https://stream13.polskieradio.pl/pr3/pr3.sdp/playlist.m3u8", StationSource.Curated),
    )

    @Test
    fun `usuwa duplikaty listy kuratorowanej po nazwie i po strumieniu`() {
        val discovered = listOf(
            station("rb:1", "Radio RMF FM", "http://195.150.20.5/rmf_fm"), // ta sama nazwa bez „Radio”
            station("rb:2", "PR3 Trojka", "http://stream13.polskieradio.pl/pr3/pr3.sdp/playlist.m3u8?x=1"), // ten sam strumień
            station("rb:3", "Radio Kampus", "https://s1.radiokampus.fm/kampus"),
        )
        assertEquals(listOf("rb:3"), StationMerger.discoverWithoutDuplicates(curated, discovered).map { it.id })
    }

    @Test
    fun `radio w srodku nazwy nie zmienia tozsamosci`() {
        assertEquals(StationText.identityKey("Antyradio"), StationText.identityKey("Anty Radio"))
    }

    @Test
    fun `z duplikatow w katalogu zostaje pierwszy czyli najpopularniejszy`() {
        val discovered = listOf(
            station("rb:1", "Radio Kampus", "https://a.example/kampus"),
            station("rb:2", "RADIO KAMPUS", "https://b.example/kampus"),
        )
        assertEquals(listOf("rb:1"), StationMerger.discoverWithoutDuplicates(curated, discovered).map { it.id })
    }

    @Test
    fun `klucz wyszukiwania ignoruje wielkosc liter i polskie znaki`() {
        assertEquals("polskie radio trojka lodz", StationText.searchKey("Polskie Radio Trójka", "Łódź"))
        assertEquals("zlote przeboje", StationText.searchKey("Złote Przeboje!"))
    }
}
