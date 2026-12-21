package io.github.rzezimioszek.powerradio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.rzezimioszek.powerradio.core.data.StationRepository
import io.github.rzezimioszek.powerradio.core.model.Genres
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.core.ui.PlayerActions
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import io.github.rzezimioszek.powerradio.screen.ScreenSettings
import io.github.rzezimioszek.powerradio.screen.ScreenSettingsRepository
import io.github.rzezimioszek.powerradio.ui.BrowseActions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StationTab(val label: String) {
    Favorites("Ulubione"),
    Curated("Polecane"),
    Discover("Odkrywaj"),
    Recent("Ostatnie"),
}

enum class DiscoverStatus { Idle, Loading, Failed }

data class RadioUiState(
    val tab: StationTab = StationTab.Curated,
    /** null = wyszukiwanie zamknięte; "" = otwarte, puste. */
    val query: String? = null,
    /** Lista do wyświetlenia: bieżąca zakładka albo wyniki wyszukiwania. */
    val stations: List<Station> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val nowPlaying: NowPlaying? = null,
    val discoverStatus: DiscoverStatus = DiscoverStatus.Idle,
    val isLoaded: Boolean = false,
    val screen: ScreenSettings? = null,
    /** Najczęstsze gatunki bieżącej listy (tylko w dużym katalogu „Odkrywaj”). */
    val genres: List<String> = emptyList(),
    val genre: String? = null,
)

/**
 * Stan ekranu przeglądania. Odtwarzanie obsługuje [PlaybackConnection] (wspólne z trybem AOD
 * i wygaszaczem), a stan odtwarzacza żyje w serwisie — zamknięcie aktywności nie przerywa dźwięku.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val repository: StationRepository,
    connection: PlaybackConnection,
    private val screenSettings: ScreenSettingsRepository,
) : ViewModel(), PlayerActions by connection, BrowseActions {

    private val tab = MutableStateFlow<StationTab?>(null) // null do czasu wyboru zakładki startowej
    private val query = MutableStateFlow<String?>(null)
    private val discoverStatus = MutableStateFlow(DiscoverStatus.Idle)
    private val genre = MutableStateFlow<String?>(null)

    private val visibleStations: Flow<List<Station>> = combine(tab, query) { t, q -> t to q }
        .flatMapLatest { (t, q) ->
            when {
                !q.isNullOrBlank() -> flowOf(q).debounce(SEARCH_DEBOUNCE_MS).flatMapLatest { repository.search(it) }
                t == null -> flowOf(emptyList())
                else -> stationsFor(t)
            }
        }

    private val browse = combine(tab, query, visibleStations, genre) { t, q, stations, g ->
        val genres = if (t == StationTab.Discover && q == null) topGenres(stations) else emptyList()
        val selected = g?.takeIf { it in genres }
        Browse(t, q, if (selected == null) stations else stations.filter { selected in it.genres }, genres, selected)
    }

    val state: StateFlow<RadioUiState> = combine(
        browse,
        repository.favoriteIds.onStart { emit(emptySet()) },
        connection.nowPlaying,
        discoverStatus,
        screenSettings.settings.onStart<ScreenSettings?> { emit(null) },
    ) { b, favorites, nowPlaying: NowPlaying?, status, screen ->
        RadioUiState(
            tab = b.tab ?: StationTab.Curated,
            query = b.query,
            stations = b.stations,
            favoriteIds = favorites,
            nowPlaying = nowPlaying,
            discoverStatus = status,
            isLoaded = b.tab != null,
            screen = screen,
            genres = b.genres,
            genre = b.genre,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RadioUiState())

    init {
        viewModelScope.launch {
            // Start w ulubionych, jeśli są — to najczęstszy wybór na telefonie i TV.
            tab.value = if (repository.favorites.first().isNotEmpty()) StationTab.Favorites else StationTab.Curated
        }
        refreshCatalogs(force = false)
    }

    override fun selectTab(newTab: StationTab) {
        if (tab.value != newTab) genre.value = null
        tab.value = newTab
        if (newTab == StationTab.Discover && discoverStatus.value == DiscoverStatus.Failed) refreshCatalogs(force = true)
    }

    override fun selectGenre(newGenre: String?) {
        genre.value = newGenre
    }

    override fun openSearch() = query.update { it ?: "" }

    override fun setQuery(text: String) = query.update { text }

    override fun closeSearch() = query.update { null }

    override fun refreshCatalogs(force: Boolean) {
        viewModelScope.launch {
            discoverStatus.value = DiscoverStatus.Loading
            val result = repository.refresh(force)
            discoverStatus.value = if ("Radio Browser" in result.errors) DiscoverStatus.Failed else DiscoverStatus.Idle
        }
    }

    fun updateScreenSettings(settings: ScreenSettings) {
        viewModelScope.launch {
            screenSettings.setIdleAction(settings.idleAction)
            screenSettings.setIdleMinutes(settings.idleMinutes)
        }
    }

    private fun stationsFor(tab: StationTab): Flow<List<Station>> = when (tab) {
        StationTab.Favorites -> repository.favorites
        StationTab.Curated -> repository.curated
        StationTab.Discover -> repository.discover
        StationTab.Recent -> repository.recents
    }

    private data class Browse(
        val tab: StationTab?,
        val query: String?,
        val stations: List<Station>,
        val genres: List<String>,
        val genre: String?,
    )

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
        const val MAX_GENRES = 12
        const val MIN_GENRE_STATIONS = 5

        fun topGenres(stations: List<Station>): List<String> = stations
            .flatMap { it.genres }
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= MIN_GENRE_STATIONS }
            .entries
            .sortedByDescending { it.value }
            .distinctBy { Genres.label(it.key) } // „pop” i „pop music” to jeden chip „Pop”
            .take(MAX_GENRES)
            .map { it.key }
    }
}
