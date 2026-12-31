package io.github.rzezimioszek.powerradio.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import io.github.rzezimioszek.powerradio.DiscoverStatus
import io.github.rzezimioszek.powerradio.RadioUiState
import io.github.rzezimioszek.powerradio.StationTab
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.Genres
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationSource
import io.github.rzezimioszek.powerradio.core.model.details
import io.github.rzezimioszek.powerradio.core.ui.NowPlayingPane
import io.github.rzezimioszek.powerradio.core.ui.PlayerActions
import io.github.rzezimioszek.powerradio.core.ui.ScreenControls
import io.github.rzezimioszek.powerradio.core.ui.StationLogo
import io.github.rzezimioszek.powerradio.ui.rememberSoundControls
import io.github.rzezimioszek.powerradio.ui.BrowseActions
import io.github.rzezimioszek.powerradio.ui.CountriesDialog
import io.github.rzezimioszek.powerradio.ui.FavoritesOrderDialog
import io.github.rzezimioszek.powerradio.ui.ScreenActions
import io.github.rzezimioszek.powerradio.ui.ScreenSettingsDialog
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

/**
 * Google TV: lista stacji po lewej (~40%), odtwarzacz po prawej — ten sam [NowPlayingPane]
 * co na telefonie. Fokus na stacji pokazuje jej podgląd, OK ją włącza, przytrzymanie OK
 * dodaje do ulubionych, strzałka w prawo przechodzi do przycisków odtwarzacza.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRadioApp(state: RadioUiState, actions: PlayerActions, browse: BrowseActions, screen: ScreenActions) {
    val listFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val selectedTabFocus = remember { FocusRequester() }
    var focusedStation by remember { mutableStateOf<Station?>(null) }
    var listHasFocus by remember { mutableStateOf(false) }
    var paneHasFocus by remember { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // Fokus na listę ustawiamy sami tylko raz, na starcie — potem decyduje użytkownik.
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    // Podgląd dotyczy bieżącej listy; po zmianie zakładki lub filtra stary jest nieaktualny.
    LaunchedEffect(state.tab, state.genre, state.country, state.query) { focusedStation = null }
    // Zmiana z telefonu (albo kanałem ±) ma być od razu widoczna, a nie schowana pod podglądem.
    LaunchedEffect(state.nowPlaying?.station?.id, state.screen?.visual, state.screen?.showCovers) { focusedStation = null }

    // Wstecz: z odtwarzacza wraca do listy, z wyszukiwania zamyka je; z listy wychodzi z aplikacji
    // (radio gra dalej w tle).
    BackHandler(enabled = paneHasFocus || state.query != null) {
        if (state.query != null && !paneHasFocus) browse.closeSearch()
        runCatching { listFocus.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Margines bezpieczny dla telewizorów z overscanem.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.4f)
                .fillMaxHeight(),
        ) {
            TvHeader(state, browse, selectedTabFocus, onOpenSettings = { showSettings = true })
            Spacer(Modifier.height(12.dp))
            if (state.stations.isEmpty()) {
                TvEmptyState(state, Modifier.fillMaxSize())
            } else {
                Box(Modifier.onFocusChanged { listHasFocus = it.hasFocus }) {
                    TvStationList(
                        state = state,
                        actions = actions,
                        listFocus = listFocus,
                        // Strzałka w prawo z listy trafia od razu w Play/Pauza, a nie w najbliższy przycisk.
                        rightFocus = if (state.nowPlaying != null) playFocus else null,
                        // Strzałka w górę z pierwszej stacji wraca do bieżącej zakładki (gdy nie ma filtrów).
                        upFocus = if (state.query == null && state.genres.isEmpty() && !state.showCountries && !state.canReorder) selectedTabFocus else null,
                        requestInitialFocus = !initialFocusDone,
                        onInitialFocus = { initialFocusDone = true },
                        onStationFocused = { focusedStation = it },
                    )
                }
            }
        }

        Spacer(Modifier.width(32.dp))

        Box(
            Modifier
                .fillMaxSize()
                .onFocusChanged { paneHasFocus = it.hasFocus },
            contentAlignment = Alignment.Center,
        ) {
            val nowPlaying = state.nowPlaying
            val preview = focusedStation?.takeIf { listHasFocus && it.id != nowPlaying?.station?.id }
            if (nowPlaying != null) {
                // Odtwarzacz zostaje w układzie także pod podglądem (przezroczysty), żeby strzałka
                // w prawo z listy zawsze miała dokąd przenieść fokus.
                NowPlayingPane(
                    nowPlaying = nowPlaying,
                    actions = actions,
                    modifier = Modifier.fillMaxSize().alpha(if (preview == null) 1f else 0f),
                    screen = ScreenControls(screen::showAmbient, screen::screenOff, "Czarny ekran"),
                    sound = rememberSoundControls(state, screen),
                    playButtonModifier = Modifier.focusRequester(playFocus),
                )
            }
            when {
                preview != null -> StationPreview(preview, isFavorite = preview.id in state.favoriteIds)
                nowPlaying == null -> Text(
                    "Wybierz stację z listy i naciśnij OK",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val settings = state.screen
    if (showSettings && settings != null) {
        ScreenSettingsDialog(settings, screen, onDismiss = { showSettings = false })
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class) // FilterChip w tv-material 1.1 jest jeszcze eksperymentalny
@Composable
private fun TvHeader(
    state: RadioUiState,
    browse: BrowseActions,
    selectedTab: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Power Radio", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = browse::playRandom) {
            Icon(painterResource(UiR.drawable.ic_shuffle), contentDescription = "Losuj stację z listy")
        }
        IconButton(onClick = { if (state.query == null) browse.openSearch() else browse.closeSearch() }) {
            Icon(
                painterResource(if (state.query == null) UiR.drawable.ic_search else UiR.drawable.ic_close),
                contentDescription = if (state.query == null) "Szukaj stacji" else "Zamknij wyszukiwanie",
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(painterResource(UiR.drawable.ic_bedtime), contentDescription = "Ustawienia")
        }
    }
    Spacer(Modifier.height(8.dp))
    if (state.query != null) {
        TvSearchField(state.query, browse)
    } else if (state.isLoaded) {
        // Pasek zakładek powstaje dopiero po wyborze zakładki startowej: TabRow zapamiętuje
        // pierwszy indeks jako cel fokusu przy wejściu z dołu.
        // Zakładki TV przełączają się już przy najechaniu fokusem. Wejście w pasek (strzałka w górę
        // z listy) trafia w bieżącą zakładkę, a nie w pierwszą.
        TabRow(selectedTabIndex = state.tab.ordinal, modifier = Modifier.focusRestorer(selectedTab)) {
            StationTab.entries.forEach { tab ->
                Tab(
                    selected = tab == state.tab,
                    modifier = if (tab == state.tab) Modifier.focusRequester(selectedTab) else Modifier,
                    onFocus = { browse.selectTab(tab) },
                    onClick = { browse.selectTab(tab) },
                ) {
                    Text(tab.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        if (state.showCountries) TvCountryChips(state, browse)
        if (state.canReorder) TvReorderChip(state, browse)
        if (state.genres.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                item {
                    FilterChip(selected = state.genre == null, onClick = { browse.selectGenre(null) }) { Text("Wszystkie") }
                }
                items(state.genres, key = { it }) { genre ->
                    FilterChip(
                        selected = genre == state.genre,
                        onClick = { browse.selectGenre(if (genre == state.genre) null else genre) },
                    ) { Text(Genres.label(genre)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvReorderChip(state: RadioUiState, browse: BrowseActions) {
    var showOrder by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(8.dp))
    FilterChip(selected = false, onClick = { showOrder = true }) { Text("Zmień kolejność…") }
    if (showOrder) FavoritesOrderDialog(state.stations, isTv = true, browse::reorderFavorites, onDismiss = { showOrder = false })
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvCountryChips(state: RadioUiState, browse: BrowseActions) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        item {
            FilterChip(selected = false, onClick = { showPicker = true }) {
                Text(if (state.countries.size > 1) "Kraje…" else "Dodaj stacje z innych krajów…")
            }
        }
        if (state.countries.size > 1) {
            item {
                FilterChip(selected = state.country == null, onClick = { browse.selectCountry(null) }) { Text("Wszystkie") }
            }
            items(state.countries, key = { it }) { code ->
                FilterChip(
                    selected = code == state.country,
                    onClick = { browse.selectCountry(if (code == state.country) null else code) },
                ) { Text(Countries.name(code)) }
            }
        }
    }
    if (showPicker) CountriesDialog(state.countries, browse::setCountries, onDismiss = { showPicker = false })
}

@Composable
private fun TvSearchField(query: String, browse: BrowseActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    var text by rememberSaveable { mutableStateOf(query) }
    TextField(
        value = text,
        onValueChange = {
            text = it
            browse.setQuery(it)
        },
        placeholder = { androidx.compose.material3.Text("Nazwa, miasto, gatunek") },
        singleLine = true,
        colors = TextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvStationList(
    state: RadioUiState,
    actions: PlayerActions,
    listFocus: FocusRequester,
    rightFocus: FocusRequester?,
    upFocus: FocusRequester?,
    requestInitialFocus: Boolean,
    onInitialFocus: () -> Unit,
    onStationFocused: (Station) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentId = state.nowPlaying?.station?.id
    // Fokus startowy: grająca stacja, a jeśli jej nie ma na liście — pierwsza.
    val initialIndex = state.stations.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    LaunchedEffect(state.tab, state.query == null, state.genre, state.country) {
        listState.scrollToItem(initialIndex)
    }
    LaunchedEffect(Unit) {
        if (!requestInitialFocus || state.query != null) return@LaunchedEffect
        // Elementy listy powstają dopiero przy pierwszym układzie — czekamy na nie kilka klatek.
        repeat(10) {
            withFrameNanos { }
            if (runCatching { listFocus.requestFocus() }.isSuccess) {
                onInitialFocus()
                return@LaunchedEffect
            }
        }
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(listFocus),
    ) {
        itemsIndexed(state.stations, key = { _, station -> station.id }) { index, station ->
            val isFavorite = station.id in state.favoriteIds
            ListItem(
                selected = station.id == currentId,
                onClick = { actions.playStation(station, state.stations) },
                onLongClick = { actions.toggleFavorite(station) },
                headlineContent = { Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = station.details()?.let { details ->
                    { Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                },
                leadingContent = { StationLogo(station, size = 40.dp) },
                trailingContent = if (isFavorite) {
                    { Icon(painterResource(UiR.drawable.ic_favorite), contentDescription = "Ulubiona", Modifier.size(20.dp)) }
                } else {
                    null
                },
                modifier = Modifier
                    .then(if (index == initialIndex) Modifier.focusRequester(listFocus) else Modifier)
                    .focusProperties {
                        if (rightFocus != null) right = rightFocus
                        if (index == 0 && upFocus != null) up = upFocus
                    }
                    .onFocusChanged { if (it.isFocused) onStationFocused(station) },
            )
        }
    }
}

/** Podgląd stacji pod fokusem, zanim użytkownik ją włączy. */
@Composable
private fun StationPreview(station: Station, isFavorite: Boolean) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        StationLogo(station, size = 180.dp)
        Spacer(Modifier.height(24.dp))
        Text(station.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        station.details()?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (station.source == StationSource.Curated) "Polecana stacja" else "Z katalogu Radio Browser",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        Text(
            "OK — słuchaj  ·  przytrzymaj OK — ${if (isFavorite) "usuń z ulubionych" else "dodaj do ulubionych"}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun TvEmptyState(state: RadioUiState, modifier: Modifier = Modifier) {
    val text = when {
        !state.isLoaded -> "Wczytywanie…"
        state.query != null -> if (state.query.isBlank()) "Wpisz nazwę stacji, miasto lub gatunek" else "Nic nie znaleziono"
        state.tab == StationTab.Favorites -> "Przytrzymaj OK na stacji, aby dodać ją do ulubionych"
        state.tab == StationTab.Recent -> "Tu pojawią się ostatnio słuchane stacje"
        state.tab == StationTab.Discover && state.discoverStatus == DiscoverStatus.Loading -> "Pobieranie katalogu Radio Browser…"
        state.tab == StationTab.Discover -> "Nie udało się pobrać katalogu stacji — wróć do tej zakładki, aby spróbować ponownie"
        else -> "Brak stacji"
    }
    Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
