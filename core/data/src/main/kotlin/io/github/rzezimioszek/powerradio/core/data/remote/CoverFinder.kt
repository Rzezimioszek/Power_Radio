package io.github.rzezimioszek.powerradio.core.data.remote

import android.os.SystemClock
import android.util.Log
import io.github.rzezimioszek.powerradio.core.data.StationText
import io.github.rzezimioszek.powerradio.core.model.Cover
import io.github.rzezimioszek.powerradio.core.model.Track
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Szuka okładki granego utworu w publicznym katalogu Apple (iTunes Search API, bez klucza).
 * Lepszy brak okładki niż cudza: wynik musi zgadzać się i wykonawcą, i tytułem.
 */
@Singleton
class CoverFinder @Inject constructor(private val http: HttpJson) {

    /** Ostatnie wyniki, także „nie ma” (null) — stacje często powtarzają utwory i metadane. */
    private val cache = object : LinkedHashMap<Track, Cover?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Track, Cover?>) = size > CACHE_SIZE
    }
    private var pausedUntil = 0L

    suspend fun find(track: Track): Cover? {
        val term = CoverMatcher.searchTerm(track) ?: return null
        synchronized(cache) { if (cache.containsKey(track)) return cache[track] }
        if (SystemClock.elapsedRealtime() < pausedUntil) return null
        val cover = try {
            val query = URLEncoder.encode(term, "UTF-8")
            val body = http.get("$SEARCH_URL&term=$query").body ?: return null
            CoverMatcher.best(track, json.decodeFromString<SearchResponse>(body).results)
        } catch (e: IOException) {
            // Brak sieci albo limit zapytań: nie dobijamy się przy każdym utworze.
            Log.i(TAG, "Okładka niedostępna: ${e.message}")
            pausedUntil = SystemClock.elapsedRealtime() + PAUSE_AFTER_ERROR_MS
            return null
        } catch (e: SerializationException) {
            Log.w(TAG, "Nieoczekiwana odpowiedź katalogu", e)
            null
        }
        synchronized(cache) { cache[track] = cover }
        return cover
    }

    @Serializable
    internal data class SearchResponse(val results: List<SongResult> = emptyList())

    private companion object {
        const val TAG = "CoverFinder"
        const val SEARCH_URL = "https://itunes.apple.com/search?media=music&entity=song&country=PL&limit=10"
        const val CACHE_SIZE = 100
        const val PAUSE_AFTER_ERROR_MS = 60_000L
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
internal data class SongResult(
    val artistName: String? = null,
    val trackName: String? = null,
    val artworkUrl100: String? = null,
    val trackViewUrl: String? = null,
)

/** Dopasowanie wyników katalogu do tytułu ze strumienia (stacje piszą je bardzo różnie). */
internal object CoverMatcher {
    private val brackets = Regex("\\([^)]*\\)|\\[[^]]*]")
    private val featuring = Regex("(?i)\\s(feat|ft|featuring)\\b.*")
    private val artistSeparators = Regex("(?i)\\s*(?:[,;/&+]|\\s(?:feat|ft|featuring|vs|x|i|and)\\b\\.?)\\s*")

    /** Zapytanie do katalogu; null, gdy nie znamy wykonawcy (audycja, wiadomości, reklama). */
    fun searchTerm(track: Track): String? {
        val artist = track.artist?.replace(featuring, "")?.trim().orEmpty()
        val title = title(track.title)
        return if (artist.isEmpty() || title.isEmpty()) null else "$artist ${track.title.replace(brackets, " ").replace(featuring, "").trim()}"
    }

    fun best(track: Track, results: List<SongResult>): Cover? {
        val artist = track.artist ?: return null
        val matching = results.filter { result ->
            val name = result.trackName ?: return@filter false
            val by = result.artistName ?: return@filter false
            result.artworkUrl100 != null &&
                (sameArtist(artist, by) && title(track.title) == title(name) ||
                    // Część stacji nadaje „Tytuł - Wykonawca”.
                    sameArtist(track.title, by) && title(artist) == title(name))
        }
        // Wersja o dokładnie takim tytule przed koncertową lub remiksem.
        val exact = StationText.searchKey(track.title)
        val result = matching.firstOrNull { StationText.searchKey(it.trackName) == exact } ?: matching.firstOrNull() ?: return null
        return Cover(imageUrl = result.artworkUrl100!!.replace("100x100", "600x600"), link = result.trackViewUrl)
    }

    private fun title(text: String) = StationText.searchKey(text.replace(brackets, " ").replace(featuring, ""))

    /** Wystarczy jeden wspólny wykonawca: „David Guetta ft. Sia” = „David Guetta”. */
    private fun sameArtist(a: String, b: String): Boolean {
        val first = artists(a)
        return artists(b).any { it in first }
    }

    private fun artists(text: String): Set<String> =
        (text.split(artistSeparators) + text).map { StationText.searchKey(it) }.filterTo(HashSet()) { it.isNotEmpty() }
}
