package io.github.rzezimioszek.powerradio.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CountriesTest {
    @Test
    fun `polska jest zawsze pierwsza a nieznane kody odpadaja`() {
        assertEquals(listOf("PL"), Countries.normalize(emptyList()))
        assertEquals(listOf("PL", "DE", "US"), Countries.normalize(listOf("US", "XX", "DE")))
    }

    @Test
    fun `kazdy kraj ma polska nazwe i wystepuje raz`() {
        assertEquals("Niemcy", Countries.name("DE"))
        assertEquals("Wielka Brytania", Countries.name("GB"))
        assertTrue(Countries.all.all { Countries.name(it) != it })
        assertEquals(Countries.all.size, Countries.all.distinct().size)
        assertFalse(Countries.POLAND in Countries.foreignByName())
    }

    @Test
    fun `podpis pokazuje kraj tylko przy zagranicznych`() {
        val station = Station("a", "A", city = "Berlin", genres = listOf("pop"), streams = listOf(Stream("https://x")), country = "DE")
        assertEquals("Niemcy · Berlin · Pop", station.details())
        assertEquals("Berlin · Pop", station.copy(country = null).details())
    }
}
