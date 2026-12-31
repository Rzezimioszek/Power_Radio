package io.github.rzezimioszek.powerradio.core.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.rzezimioszek.powerradio.core.model.Cover
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.model.Track
import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualMode
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualizerButton
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualizerView

private val PillShape = RoundedCornerShape(50)

/** Miejsce na nazwę, utwór i przyciski pod grafiką. */
private val ControlsHeight = 300.dp

/**
 * Przyciski trybów ekranu pod odtwarzaczem. Etykieta „wyłączenia” różni się na telefonie
 * („Wyłącz ekran”) i TV („Czarny ekran”).
 */
data class ScreenControls(
    val onAmbient: () -> Unit,
    val onScreenOff: () -> Unit,
    val screenOffLabel: String = "Wyłącz ekran",
)

/** Korektor i wizualizacja w odtwarzaczu. */
data class SoundControls(
    val waveform: WaveformSource,
    val visual: VisualMode,
    /** Do czego wraca przełączanie po słupkach i fali: okładka albo samo logo. */
    val still: VisualMode,
    val onVisual: (VisualMode) -> Unit,
    val onFullscreenVisual: () -> Unit,
    val onEqualizer: () -> Unit,
    /** false, gdy ustawienia dotyczą sterowanego telewizora: tu nie ma dźwięku, który można by narysować. */
    val isLocal: Boolean = true,
)

/**
 * Pełny widok odtwarzania: na telefonie jako osobny ekran, na TV i tablecie jako prawy panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NowPlayingPane(
    nowPlaying: NowPlaying,
    actions: PlayerActions,
    modifier: Modifier = Modifier,
    screen: ScreenControls? = null,
    sound: SoundControls? = null,
    /** Np. FocusRequester przycisku odtwarzania — cel fokusu na TV. */
    playButtonModifier: Modifier = Modifier,
    /** Odstęp od pasków systemowych; tło (poświata) sięga mimo to krawędzi ekranu. */
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Delikatna poświata w kolorze logotypu u góry ekranu.
    val glow = rememberStationColor(nowPlaying.station)
    BoxWithConstraints(
        modifier
            .background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.28f), Color.Transparent)))
            .padding(contentPadding)
            .padding(24.dp),
    ) {
        // TV ma tylko 540 dp wysokości: grafika oddaje miejsce przyciskom.
        val artSize = (maxHeight - ControlsHeight).coerceIn(96.dp, 200.dp)
        val showSource = maxHeight >= 600.dp
        // Na niskim ekranie ciaśniej, żeby zmieścił się też drugi wiersz przycisków.
        val gap = if (maxHeight < 480.dp) 0.5f else 1f
        Column(
            // Gdy i to nie wystarczy (telefon w poziomie), panel się przewija.
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val cover = nowPlaying.cover
            // Dotknięcie grafiki przełącza: okładka (lub logo) → słupki → fala. Na TV służy do tego menu pod spodem.
            val artModifier = if (sound == null || !sound.isLocal || isTelevision()) {
                Modifier
            } else {
                Modifier.clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = "Pokaż: ${sound.visual.next(sound.still).label}",
                ) { sound.onVisual(sound.visual.next(sound.still)) }
            }
            Box(artModifier) {
                when {
                    sound != null && sound.isLocal && !sound.visual.isStill -> VisualizerView(
                        mode = sound.visual,
                        source = sound.waveform,
                        isPlaying = nowPlaying.isPlaying,
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().height(minOf(artSize, 180.dp)),
                    )
                    cover == null || sound?.visual == VisualMode.Logo -> StationLogo(nowPlaying.station, size = minOf(artSize, 180.dp))
                    else -> TrackCover(cover, nowPlaying.station, artSize, showSource)
                }
            }
            Spacer(Modifier.height(24.dp * gap))
            Text(nowPlaying.station.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                text = statusLine(nowPlaying),
                style = MaterialTheme.typography.titleMedium,
                color = if (nowPlaying.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(32.dp * gap))
            PlayerControls(nowPlaying, actions, playButtonModifier = playButtonModifier)
            Spacer(Modifier.height(16.dp * gap))
            // Na wąskim telefonie przyciski zawijają się do drugiego wiersza.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FavoriteButton(nowPlaying.isFavorite, onClick = { actions.toggleFavorite(nowPlaying.station) })
                SleepTimerButton(nowPlaying.sleepTimerEndsAt, onSet = actions::setSleepTimer)
                if (sound != null) {
                    IconButton(onClick = sound.onEqualizer, modifier = Modifier.focusHighlight()) {
                        Icon(painterResource(R.drawable.ic_equalizer), contentDescription = "Equalizer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    VisualizerButton(sound.visual, sound.onVisual, sound.onFullscreenVisual)
                }
                if (screen != null) {
                    TextButton(onClick = screen.onAmbient, modifier = Modifier.focusHighlight(PillShape)) {
                        Icon(painterResource(R.drawable.ic_bedtime), contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("AOD")
                    }
                    TextButton(onClick = screen.onScreenOff, modifier = Modifier.focusHighlight(PillShape)) {
                        Icon(painterResource(R.drawable.ic_power), contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(screen.screenOffLabel)
                    }
                }
            }
        }
    }
}

/**
 * Okładka utworu z małym logo stacji w rogu. Pod nią źródło: na telefonie otwiera utwór w Apple Music.
 * Do czasu wczytania obrazka widać logo stacji.
 */
@Composable
private fun TrackCover(cover: Cover, station: Station, size: Dp, showSource: Boolean) {
    val uriHandler = LocalUriHandler.current
    val isTv = isTelevision()
    var loaded by remember(cover.imageUrl) { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            StationLogo(station, size)
            AsyncImage(
                model = cover.imageUrl,
                contentDescription = "Okładka utworu",
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                modifier = Modifier.size(size).clip(RoundedCornerShape(size / 12)),
            )
            if (loaded) StationLogo(station, size / 4, modifier = Modifier.align(Alignment.BottomEnd).offset(12.dp, 12.dp))
        }
        val link = cover.link
        if (loaded && showSource) {
            Text(
                "Okładka: Apple Music",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 12.dp)
                    // Na TV byłby to zbędny przystanek dla pilota, a przeglądarki zwykle tam nie ma.
                    .then(if (link != null && !isTv) Modifier.clickable { runCatching { uriHandler.openUri(link) } } else Modifier)
                    .padding(4.dp),
            )
        }
    }
}

@Composable
private fun isTelevision() =
    LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION

@Composable
fun FavoriteButton(isFavorite: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.focusHighlight()) {
        Icon(
            painterResource(if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
            contentDescription = if (isFavorite) "Usuń z ulubionych" else "Dodaj do ulubionych",
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun PlayerControls(
    nowPlaying: NowPlaying,
    actions: PlayerActions,
    modifier: Modifier = Modifier,
    playButtonModifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions::previous, modifier = Modifier.focusHighlight()) {
            Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Poprzednia stacja")
        }
        FilledIconButton(onClick = actions::togglePlayPause, modifier = playButtonModifier.focusHighlight().size(72.dp)) {
            PlayPauseIcon(nowPlaying, Modifier.size(36.dp))
        }
        IconButton(onClick = actions::next, modifier = Modifier.focusHighlight()) {
            Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Następna stacja")
        }
    }
}

@Composable
fun PlayPauseIcon(nowPlaying: NowPlaying, modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.Center) {
        if (nowPlaying.isBuffering) CircularProgressIndicator(modifier, strokeWidth = 2.dp)
        Icon(
            painterResource(if (nowPlaying.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
            contentDescription = if (nowPlaying.isPlaying) "Pauza" else "Odtwarzaj",
            modifier = modifier,
        )
    }
}

fun statusLine(nowPlaying: NowPlaying): String = when {
    nowPlaying.error != null -> nowPlaying.error
    nowPlaying.isBuffering -> "Łączenie…"
    nowPlaying.track != null -> listOfNotNull(nowPlaying.track.artist, nowPlaying.track.title).joinToString(" – ")
    nowPlaying.isPlaying -> "Na żywo"
    else -> "Wstrzymano"
}

@Preview(showBackground = true)
@Composable
private fun NowPlayingPanePreview() {
    PowerRadioTheme(darkTheme = true, dynamicColor = false) {
        NowPlayingPane(
            NowPlaying(
                station = Station("radio357", "Radio 357", streams = listOf(Stream("https://example.com"))),
                track = Track("Kolorowy wiatr", "Edyta Górniak"),
                isPlaying = true,
            ),
            actions = object : PlayerActions {
                override fun playStation(station: Station, queue: List<Station>) = Unit
                override fun togglePlayPause() = Unit
                override fun next() = Unit
                override fun previous() = Unit
                override fun toggleFavorite(station: Station) = Unit
            },
        )
    }
}
