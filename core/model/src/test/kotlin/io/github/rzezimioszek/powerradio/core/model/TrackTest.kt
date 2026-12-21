package io.github.rzezimioszek.powerradio.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackTest {

    @Test
    fun `rozbija wykonawce i tytul`() {
        assertEquals(Track("Kolorowy wiatr", "Edyta Górniak"), Track.fromStreamTitle("Edyta Górniak - Kolorowy wiatr"))
    }

    @Test
    fun `obsluguje polpauze i dzieli tylko na pierwszym separatorze`() {
        assertEquals(Track("Song - Live", "Artist"), Track.fromStreamTitle("Artist – Song - Live"))
    }

    @Test
    fun `tekst bez separatora to sam tytul`() {
        assertEquals(Track("Serwis informacyjny"), Track.fromStreamTitle("  Serwis informacyjny "))
    }

    @Test
    fun `puste wpisy i nazwa stacji sa pomijane`() {
        assertNull(Track.fromStreamTitle(null))
        assertNull(Track.fromStreamTitle(" - "))
        assertNull(Track.fromStreamTitle("RMF FM", stationName = "RMF FM"))
    }
}
