package io.github.rzezimioszek.powerradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rzezimioszek.powerradio.DiscoverStatus
import io.github.rzezimioszek.powerradio.RadioUiState
import io.github.rzezimioszek.powerradio.StationTab
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.Genres
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.details
import io.github.rzezimioszek.powerradio.core.ui.FavoriteButton
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.core.ui.NowPlayingPane
import io.github.rzezimioszek.powerradio.core.ui.PlayPauseIcon
import io.github.rzezimioszek.powerradio.core.ui.PlayerActions
import io.github.rzezimioszek.powerradio.core.ui.ScreenControls
import io.github.rzezimioszek.powerradio.screen.ScreenSettings
import io.github.rzezimioszek.powerradio.core.ui.StationLogo
import io.github.rzezimioszek.powerradio.core.ui.statusLine
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

/** Przeglądanie katalogu: zakładki, wyszukiwanie, odświeżanie. */
interface BrowseActions {
    fun selectTab(newTab: StationTab)
    /** null = wszystkie gatunki. */
    fun selectGenre(newGenre: String?)
    /** null = wszystkie wybrane kraje. */
    fun selectCountry(newCountry: String?)
    /** Kraje, z których katalog „Odkrywaj” pobiera stacje. */
    fun setCountries(codes: Set<String>)
    fun openSearch()
    fun setQuery(text: String)
    fun closeSearch()
    fun refreshCatalogs(force: Boolean)
}

/** Tryby ekranu (AOD, wygaszenie) i ich ustawienia — wymagają aktywności, więc obsługuje je MainActivity. */
interface ScreenActions {
    val isTv: Boolean
    fun showAmbient()
    fun screenOff()
    fun updateSettings(settings: ScreenSettings)
    /** null, gdy urządzenie nie ma systemowych ustawień wygaszacza (część TV). */
    val openScreensaverSettings: (() -> Unit)?
}

private val ScreenActions.screenOffLabel get() = if (isTv) "Czarny ekran" else "Wyłącz ekran"

private fun ScreenActions.controls() = ScreenControls(::showAmbient, ::screenOff, screenOffLabel)

/** Szerokość, od której pokazujemy dwa panele (lista + odtwarzacz): tablety, składane, TV. */
private val TwoPaneMinWidth = 840.dp

@Composable
fun RadioApp(state: RadioUiState, actions: PlayerActions, browse: BrowseActions, screen: ScreenActions) {
    if (state.query != null) BackHandler { browse.closeSearch() }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val header: @Composable () -> Unit = { BrowseHeader(state, browse, screen, onOpenSettings = { showSettings = true }) }
        if (maxWidth >= TwoPaneMinWidth) TwoPaneLayout(state, actions, browse, screen, header) else PhoneLayout(state, actions, browse, screen, header)
    }
    val settings = state.screen
    if (showSettings && settings != null) {
        ScreenSettingsDialog(settings, screen, onDismiss = { showSettings = false })
    }
}

@Composable
private fun TwoPaneLayout(
    state: RadioUiState,
    actions: PlayerActions,
    browse: BrowseActions,
    screen: ScreenActions,
    header: @Composable () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Row(Modifier.safeDrawingPadding()) {
            Column(Modifier.fillMaxHeight().fillMaxWidth(0.35f)) {
                header()
                BrowsePane(state, actions, browse, Modifier.fillMaxSize())
            }
            VerticalDivider()
            val nowPlaying = state.nowPlaying
            if (nowPlaying != null) {
                NowPlayingPane(nowPlaying, actions, Modifier.fillMaxSize(), screen.controls())
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Wybierz stację z listy", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

@Composable
private fun PhoneLayout(
    state: RadioUiState,
    actions: PlayerActions,
    browse: BrowseActions,
    screen: ScreenActions,
    header: @Composable () -> Unit,
) {
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val nowPlaying = state.nowPlaying

    if (showPlayer && nowPlaying != null) {
        BackHandler { showPlayer = false }
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                NowPlayingPane(nowPlaying, actions, Modifier.fillMaxSize(), screen.controls(), contentPadding = WindowInsets.safeDrawing.asPaddingValues())
                IconButton(onClick = { showPlayer = false }, modifier = Modifier.safeDrawingPadding().padding(8.dp)) {
                    Icon(painterResource(UiR.drawable.ic_expand_more), contentDescription = "Zwiń odtwarzacz")
                }
            }
        }
        return
    }

    Scaffold(
        topBar = header,
        bottomBar = { nowPlaying?.let { MiniPlayer(it, actions, onExpand = { showPlayer = true }) } },
    ) { padding ->
        BrowsePane(state, actions, browse, Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), PaddingValues(bottom = padding.calculateBottomPadding()))
    }
}

/** Pasek tytułu z lupą albo — w trybie wyszukiwania — pole tekstowe. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseHeader(state: RadioUiState, browse: BrowseActions, screen: ScreenActions, onOpenSettings: () -> Unit) {
    val query = state.query
    if (query == null) {
        TopAppBar(
            title = { Text("Power Radio") },
            actions = {
                IconButton(onClick = browse::openSearch) {
                    Icon(painterResource(UiR.drawable.ic_search), contentDescription = "Szukaj stacji")
                }
                OverflowMenu(screen, onOpenSettings)
            },
        )
    } else {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // Tekst trzymany lokalnie: wartość wracająca asynchronicznie z ViewModelu gubiłaby
        // i przestawiała znaki przy szybkim pisaniu.
        var text by rememberSaveable { mutableStateOf(query) }
        TopAppBar(
            title = {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        browse.setQuery(it)
                    },
                    placeholder = { Text("Szukaj: nazwa, miasto, gatunek") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            },
            actions = {
                IconButton(onClick = browse::closeSearch) {
                    Icon(painterResource(UiR.drawable.ic_close), contentDescription = "Zamknij wyszukiwanie")
                }
            },
        )
    }
}

@Composable
private fun BrowsePane(
    state: RadioUiState,
    actions: PlayerActions,
    browse: BrowseActions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Column(modifier) {
        if (state.query == null) {
            PrimaryScrollableTabRow(selectedTabIndex = state.tab.ordinal, edgePadding = 8.dp) {
                StationTab.entries.forEach { tab ->
                    Tab(
                        selected = tab == state.tab,
                        onClick = { browse.selectTab(tab) },
                        text = { Text(tab.label) },
                    )
                }
            }
        }
        if (state.showCountries) CountryChips(state, browse)
        if (state.genres.isNotEmpty()) GenreChips(state, browse)
        if (state.stations.isEmpty()) {
            EmptyState(state, browse, Modifier.fillMaxSize().padding(contentPadding))
        } else {
            StationList(state, actions, Modifier.fillMaxSize(), contentPadding)
        }
    }
}

/** Filtr krajów; pierwszy przycisk otwiera wybór krajów. */
@Composable
private fun CountryChips(state: RadioUiState, browse: BrowseActions) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            AssistChip(onClick = { showPicker = true }, label = { Text(if (state.countries.size > 1) "Kraje…" else "Dodaj stacje z innych krajów…") })
        }
        if (state.countries.size > 1) {
            item {
                FilterChip(selected = state.country == null, onClick = { browse.selectCountry(null) }, label = { Text("Wszystkie") })
            }
            items(state.countries, key = { it }) { code ->
                FilterChip(
                    selected = code == state.country,
                    onClick = { browse.selectCountry(if (code == state.country) null else code) },
                    label = { Text(Countries.name(code)) },
                )
            }
        }
    }
    if (showPicker) CountriesDialog(state.countries, browse::setCountries, onDismiss = { showPicker = false })
}

/** Filtr gatunków nad listą — przydatny w katalogu „Odkrywaj” z setkami stacji. */
@Composable
private fun GenreChips(state: RadioUiState, browse: BrowseActions) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(selected = state.genre == null, onClick = { browse.selectGenre(null) }, label = { Text("Wszystkie") })
        }
        items(state.genres, key = { it }) { genre ->
            FilterChip(
                selected = genre == state.genre,
                onClick = { browse.selectGenre(if (genre == state.genre) null else genre) },
                label = { Text(Genres.label(genre)) },
            )
        }
    }
}

@Composable
private fun StationList(
    state: RadioUiState,
    actions: PlayerActions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Nowa lista (zmiana zakładki lub wyszukiwania) zaczyna się od góry.
    val listState = rememberLazyListState()
    LaunchedEffect(state.tab, state.query == null, state.genre, state.country) { listState.scrollToItem(0) }
    LazyColumn(modifier, state = listState, contentPadding = contentPadding) {
        items(state.stations, key = { it.id }) { station ->
            StationRow(
                station = station,
                isCurrent = station.id == state.nowPlaying?.station?.id,
                isFavorite = station.id in state.favoriteIds,
                onClick = { actions.playStation(station, state.stations) },
                onToggleFavorite = { actions.toggleFavorite(station) },
            )
        }
    }
}

@Composable
private fun StationRow(
    station: Station,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    ListItem(
        selected = isCurrent,
        onClick = onClick,
        leadingContent = { StationLogo(station, size = 48.dp) },
        trailingContent = { FavoriteButton(isFavorite, onToggleFavorite) },
        supportingContent = {
            station.details()?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
    ) {
        Text(
            station.name,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyState(state: RadioUiState, browse: BrowseActions, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            !state.isLoaded -> CircularProgressIndicator()
            state.query != null -> EmptyText(if (state.query.isBlank()) "Wpisz nazwę stacji, miasto lub gatunek" else "Nic nie znaleziono")
            state.tab == StationTab.Favorites -> EmptyText("Dotknij ♡ przy stacji, aby dodać ją do ulubionych")
            state.tab == StationTab.Recent -> EmptyText("Tu pojawią się ostatnio słuchane stacje")
            state.tab == StationTab.Discover && state.discoverStatus == DiscoverStatus.Loading -> {
                CircularProgressIndicator()
                Spacer(Modifier.padding(8.dp))
                EmptyText("Pobieranie katalogu Radio Browser…")
            }
            state.tab == StationTab.Discover -> {
                EmptyText("Nie udało się pobrać katalogu stacji")
                TextButton(onClick = { browse.refreshCatalogs(force = true) }) { Text("Spróbuj ponownie") }
            }
            else -> EmptyText("Brak stacji")
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MiniPlayer(nowPlaying: NowPlaying, actions: PlayerActions, onExpand: () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clickable(onClick = onExpand)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StationLogo(nowPlaying.station, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(nowPlaying.station.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    statusLine(nowPlaying),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = actions::togglePlayPause) {
                PlayPauseIcon(nowPlaying)
            }
        }
    }
}
