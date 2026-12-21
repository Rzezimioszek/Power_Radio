package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.model.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StationCatalogParserTest {

    private val bundled = File("../../stations/stations.json").readText()

    @Test
    fun `wbudowany katalog jest poprawny`() {
        val catalog = StationCatalogParser.parse(bundled)
        assertTrue(catalog.stations.size >= 8)
        assertTrue(catalog.stations.all { s -> s.streams.all { it.url.startsWith("https://") } })
        assertEquals(StreamFormat.Hls, catalog.stations.first { it.id == "pr3" }.streams.first().format)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `powtorzone id sa odrzucane`() {
        val station = """{"id":"a","name":"A","streams":[{"url":"https://x"}]}"""
        StationCatalogParser.parse("""{"version":1,"updated":"x","stations":[$station,$station]}""")
    }
}
