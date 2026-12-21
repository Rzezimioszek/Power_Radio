package io.github.rzezimioszek.powerradio.core.player

import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationLibraryTest {

    @Test
    fun `identyfikator stacji w folderze rozkłada się na folder i stację`() {
        assertEquals("favorites" to "radio357", LibraryIds.split(LibraryIds.child(LibraryIds.FAVORITES, "radio357")))
        assertEquals("genre/rock" to "rb:abc-123", LibraryIds.split(LibraryIds.child(LibraryIds.genre("rock"), "rb:abc-123")))
        assertEquals(null to "radio357", LibraryIds.split("radio357"))
    }

    @Test
    fun `zapytanie z separatorem nie psuje identyfikatora`() {
        val id = LibraryIds.child(LibraryIds.search("rock|pop"), "radio357")
        val (folder, station) = LibraryIds.split(id)
        assertEquals("radio357", station)
        assertEquals("rock pop", LibraryIds.searchOf(folder!!))
        assertNull(LibraryIds.genreOf(folder))
    }

    @Test
    fun `gatunki według liczby stacji, bez rzadkich`() {
        fun station(id: String, vararg genres: String) = Station(id, id, genres = genres.toList(), streams = listOf(Stream("https://x")))
        val stations = listOf(
            station("a", "rock", "pop"),
            station("b", "rock"),
            station("c", "rock", "pop"),
            station("d", "pop", "jazz"),
            station("e", "jazz", "jazz"),
        )
        // jazz: 2 stacje (powtórzony tag liczy się raz) — poniżej progu.
        assertEquals(listOf("pop", "rock"), StationLibrary.topGenres(stations, limit = 10))
        assertEquals(listOf("pop"), StationLibrary.topGenres(stations, limit = 1))
    }
}
