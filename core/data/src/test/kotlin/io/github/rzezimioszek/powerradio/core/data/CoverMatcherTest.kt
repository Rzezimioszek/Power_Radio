package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.data.remote.CoverMatcher
import io.github.rzezimioszek.powerradio.core.data.remote.SongResult
import io.github.rzezimioszek.powerradio.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverMatcherTest {

    private fun song(artist: String, title: String, id: String = title) = SongResult(artist, title, "https://img/$id/100x100bb.jpg", "https://music/$id")

    @Test
    fun `wielkosc liter i polskie znaki nie przeszkadzaja`() {
        val cover = CoverMatcher.best(Track("KOLOROWY WIATR", "EDYTA GÓRNIAK"), listOf(song("Edyta Gorniak", "Kolorowy Wiatr", "a")))
        assertEquals("https://img/a/600x600bb.jpg", cover?.imageUrl)
        assertEquals("https://music/a", cover?.link)
    }

    @Test
    fun `woli wersje studyjna od koncertowej`() {
        val results = listOf(song("Queen", "Radio Ga Ga (Live Aid)", "live"), song("Queen", "Radio Ga Ga", "studio"))
        assertEquals("https://music/studio", CoverMatcher.best(Track("Radio Ga Ga", "Queen"), results)?.link)
    }

    @Test
    fun `goscie w wykonawcy lub tytule`() {
        val results = listOf(song("David Guetta", "Titanium (feat. Sia)", "t"))
        assertEquals("https://music/t", CoverMatcher.best(Track("Titanium", "David Guetta ft. Sia"), results)?.link)
        assertEquals("https://music/t", CoverMatcher.best(Track("Titanium ft. Sia", "David Guetta"), results)?.link)
    }

    @Test
    fun `odwrocona kolejnosc tytul - wykonawca`() {
        assertEquals("https://music/o", CoverMatcher.best(Track("Kult", "Arahja"), listOf(song("Kult", "Arahja", "o")))?.link)
    }

    @Test
    fun `nie zgaduje przy innym wykonawcy lub tytule`() {
        assertNull(CoverMatcher.best(Track("Arahja", "Kult"), listOf(song("Cover Band", "Arahja"), song("Kult", "Baranek"))))
    }

    @Test
    fun `bez wykonawcy nie pyta katalogu`() {
        assertNull(CoverMatcher.searchTerm(Track("Serwis informacyjny")))
        assertEquals("David Guetta Titanium", CoverMatcher.searchTerm(Track("Titanium (Radio Edit)", "David Guetta feat. Sia")))
    }
}
