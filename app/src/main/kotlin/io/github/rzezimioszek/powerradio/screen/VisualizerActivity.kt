package io.github.rzezimioszek.powerradio.screen

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.player.audio.AudioTap
import io.github.rzezimioszek.powerradio.core.ui.NowPlaying
import io.github.rzezimioszek.powerradio.core.ui.PowerRadioTheme
import io.github.rzezimioszek.powerradio.core.ui.statusLine
import io.github.rzezimioszek.powerradio.core.ui.visual.FullscreenVisualizer
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualEffect
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

/**
 * Wizualizacje na pełnym ekranie. Telefon: przesunięcie w bok zmienia efekt, dotknięcie pokazuje opis.
 * Pilot TV: lewo/prawo zmienia efekt, OK pokazuje opis, kanał ± przełącza stację, Wstecz wychodzi.
 */
@AndroidEntryPoint
class VisualizerActivity : ComponentActivity() {

    @Inject lateinit var connection: PlaybackConnection
    @Inject lateinit var settings: ScreenSettingsRepository
    @Inject lateinit var audioTap: AudioTap

    private val effect = MutableStateFlow<VisualEffect?>(null) // null do czasu wczytania ostatniego

    /** Rośnie przy każdym dotknięciu lub klawiszu; opis znika po chwili od ostatniego. */
    private val interactions = MutableStateFlow(0)
    private val overlay = MutableStateFlow(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).run {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        // Zapisany efekt może zmienić też telefon sterujący telewizorem.
        lifecycleScope.launch { settings.visualEffect.distinctUntilChanged().collect { effect.value = it } }
        setContent {
            PowerRadioTheme(darkTheme = true, dynamicColor = false) {
                val nowPlaying by connection.nowPlaying.collectAsStateWithLifecycle()
                val current by effect.collectAsStateWithLifecycle()
                val isPlaying = nowPlaying?.isPlaying == true
                // Po pauzie ekran może zgasnąć jak zwykle.
                LaunchedEffect(isPlaying) {
                    if (isPlaying) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                Screen(current, nowPlaying, isPlaying)
            }
        }
    }

    @Composable
    private fun Screen(current: VisualEffect?, nowPlaying: NowPlaying?, isPlaying: Boolean) {
        val visible by overlay.collectAsStateWithLifecycle()
        val touched by interactions.collectAsStateWithLifecycle()
        LaunchedEffect(touched, visible) {
            delay(OVERLAY_MS)
            overlay.value = false
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) { detectTapGestures { overlay.value = !overlay.value } }
                .pointerInput(Unit) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragEnd = {
                            if (distance < -SWIPE.toPx()) change { it.next() }
                            if (distance > SWIPE.toPx()) change { it.previous() }
                        },
                    ) { _, amount -> distance += amount }
                },
        ) {
            if (current != null) FullscreenVisualizer(current, audioTap, isPlaying)
            AnimatedVisibility(visible && current != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Overlay(current ?: return@CompositionLocalProvider, nowPlaying)
                }
            }
        }
    }

    @Composable
    private fun Overlay(current: VisualEffect, nowPlaying: NowPlaying?) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (nowPlaying != null) {
                    Text(nowPlaying.station.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(statusLine(nowPlaying), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Efekt: ${current.label}  (◀ ▶)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            // Pilot ma przycisk Wstecz; na telefonie w trybie pełnoekranowym nie widać paska nawigacji.
            if (!isTelevision()) {
                IconButton(onClick = ::finish) {
                    Icon(painterResource(UiR.drawable.ic_close), contentDescription = "Zamknij wizualizację")
                }
            }
        }
    }

    private fun change(to: (VisualEffect) -> VisualEffect) {
        val next = to(effect.value ?: return)
        effect.value = next
        showOverlay()
        lifecycleScope.launch { settings.setVisualEffect(next) }
    }

    private fun showOverlay() {
        overlay.value = true
        interactions.value++
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> change { it.next() }
            KeyEvent.KEYCODE_DPAD_LEFT -> change { it.previous() }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> showOverlay()
            KeyEvent.KEYCODE_CHANNEL_UP -> connection.next().also { showOverlay() }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> connection.previous().also { showOverlay() }
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    companion object {
        private const val OVERLAY_MS = 4_000L
        private val SWIPE = 48.dp

        fun start(context: Context) = context.startActivity(Intent(context, VisualizerActivity::class.java))
    }
}
