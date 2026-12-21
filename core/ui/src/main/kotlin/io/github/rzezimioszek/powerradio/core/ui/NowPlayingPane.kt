package io.github.rzezimioszek.powerradio.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.model.Track

private val PillShape = RoundedCornerShape(50)

/**
 * Przyciski trybów ekranu pod odtwarzaczem. Etykieta „wyłączenia” różni się na telefonie
 * („Wyłącz ekran”) i TV („Czarny ekran”).
 */
data class ScreenControls(
    val onAmbient: () -> Unit,
    val onScreenOff: () -> Unit,
    val screenOffLabel: String = "Wyłącz ekran",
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
    /** Np. FocusRequester przycisku odtwarzania — cel fokusu na TV. */
    playButtonModifier: Modifier = Modifier,
    /** Odstęp od pasków systemowych; tło (poświata) sięga mimo to krawędzi ekranu. */
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Delikatna poświata w kolorze logotypu u góry ekranu.
    val glow = rememberStationColor(nowPlaying.station)
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.28f), Color.Transparent)))
            .padding(contentPadding)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        StationLogo(nowPlaying.station, size = 180.dp)
        Spacer(Modifier.height(24.dp))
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
        Spacer(Modifier.height(32.dp))
        PlayerControls(nowPlaying, actions, playButtonModifier = playButtonModifier)
        Spacer(Modifier.height(16.dp))
        // Na wąskim telefonie przyciski zawijają się do drugiego wiersza.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FavoriteButton(nowPlaying.isFavorite, onClick = { actions.toggleFavorite(nowPlaying.station) })
            SleepTimerButton(nowPlaying.sleepTimerEndsAt, onSet = actions::setSleepTimer)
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
