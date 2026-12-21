package io.github.rzezimioszek.powerradio.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.Stream
import io.github.rzezimioszek.powerradio.core.model.Track
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/** Przygaszone szarości: na OLED świeci niewiele pikseli i to słabo, więc ekran się nie wypala. */
private val ClockColor = Color(0xFF9A9A9A)
private val TextColor = Color(0xFF6E6E6E)

/** Co ile treść przesuwa się o kilka pikseli (ochrona przed wypaleniem). */
private const val SHIFT_INTERVAL_MS = 60_000L
private const val MAX_SHIFT_DP = 24

private val Polish = Locale.forLanguageTag("pl")
private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm", Polish)
private val DateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Polish)

/**
 * Widok „Always-On”: czarne tło, duży zegar, stacja i utwór. Wspólny dla trybu AOD w aplikacji
 * i wygaszacza ekranu ([android.service.dreams.DreamService]) na telefonie i TV.
 *
 * @param nowPlaying null, gdy nic nie gra — zostaje sam zegar.
 */
@Composable
fun AmbientDisplay(nowPlaying: NowPlaying?, modifier: Modifier = Modifier) {
    val now by currentMinute()
    val shift by pixelShift()
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        // Zegar skaluje się do szerokości: czytelny z kanapy przed TV, mieści się na telefonie.
        val clockSize = (maxWidth.value * 0.2f).coerceIn(64f, 168f).sp
        Column(
            Modifier.offset(shift.first.dp, shift.second.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(now.format(TimeFormat), color = ClockColor, fontSize = clockSize, fontWeight = FontWeight.Thin)
            Text(now.format(DateFormat), color = TextColor, fontSize = 18.sp)
            if (nowPlaying != null) {
                Spacer(Modifier.height(40.dp))
                Text(
                    nowPlaying.station.name,
                    color = ClockColor,
                    fontSize = 24.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    statusLine(nowPlaying),
                    color = TextColor,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Czarny ekran „tylko dźwięk”. Przez kilka sekund pokazuje [hint], potem nie świeci nic.
 */
@Composable
fun BlackScreen(hint: String, modifier: Modifier = Modifier) {
    var showHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(4_000)
        showHint = false
    }
    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        AnimatedVisibility(showHint, enter = fadeIn(), exit = fadeOut()) {
            Text(hint, color = TextColor, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
        }
    }
}

/** Bieżący czas, odświeżany na początku każdej minuty. */
@Composable
private fun currentMinute() = remember { mutableStateOf(LocalDateTime.now()) }.also { state ->
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            state.value = now
            delay((60 - now.second) * 1_000L - now.nano / 1_000_000 + 50)
        }
    }
}

/** Losowe przesunięcie w dp, zmieniane co minutę. */
@Composable
private fun pixelShift() = remember { mutableStateOf(0 to 0) }.also { state ->
    LaunchedEffect(Unit) {
        while (true) {
            delay(SHIFT_INTERVAL_MS)
            state.value = Random.nextInt(-MAX_SHIFT_DP, MAX_SHIFT_DP + 1) to Random.nextInt(-MAX_SHIFT_DP, MAX_SHIFT_DP + 1)
        }
    }
}

@Preview(widthDp = 400, heightDp = 800)
@Composable
private fun AmbientDisplayPreview() {
    AmbientDisplay(
        NowPlaying(
            station = Station("radio357", "Radio 357", streams = listOf(Stream("https://example.com"))),
            track = Track("Kolorowy wiatr", "Edyta Górniak"),
            isPlaying = true,
        ),
    )
}
