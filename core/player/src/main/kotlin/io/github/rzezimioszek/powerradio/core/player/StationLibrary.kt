package io.github.rzezimioszek.powerradio.core.player

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.Genres
import io.github.rzezimioszek.powerradio.core.model.Station
import kotlinx.coroutines.flow.first

/**
 * Drzewo przeglądania dla Android Auto (i innych przeglądarek multimediów):
 *
 * ```
 * root
 * ├── Ulubione   (siatka logotypów)
 * ├── Polecane   (lista kuratorowana)
 * ├── Ostatnie
 * └── Gatunki (albo „Kraje i gatunki”, gdy wybrano zagraniczne) → Niemcy…, Rock, Pop, Informacje… (stacje z listy kuratorowanej i Radio Browser)
 * ```
 *
 * Stacja w folderze ma identyfikator „folder|stationId”, dzięki czemu po wybraniu jej w aucie
 * kolejka to cały folder, a „następna/poprzednia” na kierownicy przełącza w jego obrębie.
 * W kolejce odtwarzania elementy mają już zwykłe [Station.id].
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class StationLibrary(private val repository: StationRepository) {

    /** Kolejka dla wybranego elementu (folderu lub stacji) albo zapytania głosowego. */
    data class Queue(val stations: List<Station>, val startIndex: Int)

    fun root(): MediaItem = folder(
        id = LibraryIds.ROOT,
        title = "Power Radio",
        // Dzieci korzenia to zakładki; stacje w folderach pokazujemy jako siatkę logotypów.
        extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        },
    )

    /** Dodatkowe informacje o korzeniu dla przeglądarki: obsługa wyszukiwania, styl siatki. */
    fun rootExtras(): Bundle = Bundle().apply {
        putBoolean(SEARCH_SUPPORTED, true)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
    }

    /** Dzieci folderu albo null, gdy [parentId] nie jest folderem. */
    suspend fun children(parentId: String): List<MediaItem>? = when (parentId) {
        LibraryIds.ROOT -> listOf(
            folder(LibraryIds.FAVORITES, "Ulubione"),
            folder(LibraryIds.CURATED, "Polecane"),
            folder(LibraryIds.RECENTS, "Ostatnie"),
            folder(
                LibraryIds.GENRES,
                if (repository.countries.first().size > 1) "Kraje i gatunki" else "Gatunki",
                extras = Bundle().apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM)
                },
            ),
        )
        LibraryIds.GENRES -> foreignCountries().map { folder(LibraryIds.country(it), Countries.name(it)) } +
            genres().map { folder(LibraryIds.genre(it), Genres.label(it)) }
        else -> stationsIn(parentId)?.map { it.toBrowseItem(parentId) }
    }

    /** Element o danym identyfikatorze (folder lub stacja w folderze). */
    suspend fun item(id: String): MediaItem? {
        if (id == LibraryIds.ROOT) return root()
        children(LibraryIds.ROOT)?.firstOrNull { it.mediaId == id }?.let { return it }
        if (LibraryIds.split(id).first == null) {
            LibraryIds.genreOf(id)?.let { return folder(id, Genres.label(it)) }
            LibraryIds.countryOf(id)?.let { return folder(id, Countries.name(it)) }
        }
        val (folderId, stationId) = LibraryIds.split(id)
        return repository.station(stationId)?.let { if (folderId == null) it.toMediaItem() else it.toBrowseItem(folderId) }
    }

    suspend fun search(query: String): List<Station> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return repository.search(text).first().take(SEARCH_LIMIT)
    }

    fun searchResults(query: String, stations: List<Station>): List<MediaItem> =
        stations.map { it.toBrowseItem(LibraryIds.search(query)) }

    /**
     * Zamienia elementy wysłane przez klienta na kolejkę odtwarzania:
     * - jedna stacja z folderu („folder|id”) → cały folder, start na tej stacji,
     * - zapytanie (asystent głosowy: „włącz Radio 357 w Power Radio”) → wyniki wyszukiwania,
     * - puste zapytanie („włącz Power Radio”) → ostatnia stacja lub pierwsza ulubiona,
     * - lista zwykłych identyfikatorów (aplikacja na telefonie/TV) → te stacje.
     */
    suspend fun queueFor(items: List<MediaItem>, startIndex: Int): Queue? {
        val single = items.singleOrNull()
        if (single != null) {
            val query = single.requestMetadata.searchQuery
            if (single.mediaId.isEmpty() && query != null) return queueForSearch(query)
            val (folderId, stationId) = LibraryIds.split(single.mediaId)
            if (folderId != null) {
                val station = repository.station(stationId) ?: return null
                val folder = stationsIn(folderId).orEmpty()
                val index = folder.indexOfFirst { it.id == station.id }
                return if (index >= 0) Queue(folder, index) else Queue(listOf(station), 0)
            }
        }
        val start = items.getOrNull(startIndex)?.mediaId
        val stations = items.mapNotNull { repository.station(LibraryIds.split(it.mediaId).second) }
        if (stations.isEmpty()) return null
        return Queue(stations, stations.indexOfFirst { it.id == start }.coerceAtLeast(0))
    }

    private suspend fun queueForSearch(query: String): Queue? {
        if (query.isBlank()) return defaultQueue()
        val results = search(query)
        return if (results.isEmpty()) null else Queue(results, 0)
    }

    /** Ostatnio grana stacja z listą, z której pochodzi (do wznawiania i „włącz Power Radio”). */
    suspend fun defaultQueue(): Queue? {
        val favorites = repository.favorites.first()
        val curated = repository.curated.first()
        val last = repository.lastPlayed()
        if (last != null) {
            val list = listOf(favorites, curated).firstOrNull { list -> list.any { it.id == last.id } } ?: listOf(last)
            return Queue(list, list.indexOfFirst { it.id == last.id })
        }
        val list = favorites.ifEmpty { curated }
        return if (list.isEmpty()) null else Queue(list, 0)
    }

    private suspend fun stationsIn(folderId: String): List<Station>? = when (folderId) {
        LibraryIds.FAVORITES -> repository.favorites.first()
        LibraryIds.CURATED -> repository.curated.first()
        LibraryIds.RECENTS -> repository.recents.first()
        else -> LibraryIds.genreOf(folderId)?.let { genre ->
            (repository.curated.first() + repository.discover.first())
                .filter { genre in it.genres }
                .take(GENRE_LIMIT)
        } ?: LibraryIds.countryOf(folderId)?.let { country ->
            repository.discover.first().filter { it.country == country }.take(GENRE_LIMIT)
        } ?: LibraryIds.searchOf(folderId)?.let { search(it) }
    }

    private suspend fun foreignCountries(): List<String> = repository.countries.first() - Countries.POLAND

    /** Najczęstsze gatunki wśród wszystkich stacji (z pominięciem rzadkich). */
    private suspend fun genres(): List<String> =
        topGenres(repository.curated.first() + repository.discover.first(), GENRES_SHOWN)

    private fun Station.toBrowseItem(folderId: String): MediaItem = MediaItem.Builder()
        .setMediaId(LibraryIds.child(folderId, id))
        .setMediaMetadata(metadata())
        .build()

    private fun folder(id: String, title: String, extras: Bundle? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(
                    if (id == LibraryIds.GENRES) MediaMetadata.MEDIA_TYPE_FOLDER_GENRES else MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
                )
                .apply { extras?.let(::setExtras) }
                .build(),
        )
        .build()

    internal companion object {
        /** Klucz MediaBrowserCompat: przeglądarka (Auto) pokazuje wtedy ikonę wyszukiwania. */
        const val SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        const val SEARCH_LIMIT = 50
        const val GENRE_LIMIT = 100
        const val GENRES_SHOWN = 20
        private const val MIN_STATIONS_PER_GENRE = 3

        fun topGenres(stations: List<Station>, limit: Int): List<String> = stations
            .flatMap { it.genres.distinct() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= MIN_STATIONS_PER_GENRE }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .distinctBy { Genres.label(it.key) }
            .take(limit)
            .map { it.key }
    }
}

/** Identyfikatory węzłów drzewa przeglądania. */
internal object LibraryIds {
    const val ROOT = "root"
    const val FAVORITES = "favorites"
    const val CURATED = "curated"
    const val RECENTS = "recents"
    const val GENRES = "genres"
    private const val GENRE_PREFIX = "genre/"
    private const val COUNTRY_PREFIX = "country/"
    private const val SEARCH_PREFIX = "search/"
    private const val SEPARATOR = '|'

    fun genre(name: String) = GENRE_PREFIX + name.clean()
    fun genreOf(id: String): String? = id.takeIf { it.startsWith(GENRE_PREFIX) }?.removePrefix(GENRE_PREFIX)

    fun country(code: String) = COUNTRY_PREFIX + code
    fun countryOf(id: String): String? = id.takeIf { it.startsWith(COUNTRY_PREFIX) }?.removePrefix(COUNTRY_PREFIX)

    fun search(query: String) = SEARCH_PREFIX + query.clean()
    fun searchOf(id: String): String? = id.takeIf { it.startsWith(SEARCH_PREFIX) }?.removePrefix(SEARCH_PREFIX)

    fun child(folderId: String, stationId: String) = "$folderId$SEPARATOR$stationId"

    /** (folder, stacja) dla „folder|stacja”; (null, id) dla zwykłego identyfikatora stacji. */
    fun split(id: String): Pair<String?, String> {
        val i = id.lastIndexOf(SEPARATOR)
        return if (i < 0) null to id else id.substring(0, i) to id.substring(i + 1)
    }

    private fun String.clean() = replace(SEPARATOR, ' ')
}
