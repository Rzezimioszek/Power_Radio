package io.github.rzezimioszek.powerradio.core.player

import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationMetadataTest {

    private val station = Station(id = "357", name = "Radio 357", streams = listOf(Stream("https://example.com")))

    @Test
    fun `pod stacja jest wykonawca i utwor`() {
        assertEquals("Trans-X – Living on Video", station.secondLine(Track("Living on Video", "Trans-X")))
        assertEquals("Living on Video", station.secondLine(Track("Living on Video", null)))
    }

    @Test
    fun `bez utworu sa gatunki albo nic`() {
        assertEquals("Rock", station.copy(genres = listOf("rock")).secondLine(null))
        assertNull(station.secondLine(null))
    }
}
