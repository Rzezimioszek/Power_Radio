package io.github.rzezimioszek.powerradio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.ui.PowerRadioTheme
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import io.github.rzezimioszek.powerradio.screen.AmbientActivity
import io.github.rzezimioszek.powerradio.screen.IdleAction
import io.github.rzezimioszek.powerradio.screen.ScreenSettings
import io.github.rzezimioszek.powerradio.screen.ScreenSettingsRepository
import io.github.rzezimioszek.powerradio.screen.isTelevision
import io.github.rzezimioszek.powerradio.ui.RadioApp
import io.github.rzezimioszek.powerradio.ui.ScreenActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Wspólna podstawa ekranów telefonu i TV: tryby ekranu (AOD, wygaszenie), bezczynność
 * i klawisze pilota. Podklasy dostarczają tylko interfejs ([Content]).
 */
abstract class RadioActivity : ComponentActivity(), ScreenActions {

    protected val viewModel: PlayerViewModel by viewModels()

    @Inject lateinit var connection: PlaybackConnection
    @Inject lateinit var screenSettings: ScreenSettingsRepository

    override val isTv by lazy { isTelevision() }

    /** Czas ostatniego dotknięcia lub klawisza — od niego liczymy bezczynność. */
    private val lastInteraction = MutableStateFlow(SystemClock.elapsedRealtime())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = viewModel.state.collectAsStateWithLifecycle()
            Content(state.value)
        }
        watchIdle()
    }

    @Composable
    protected abstract fun Content(state: RadioUiState)

    /**
     * Gdy radio gra i włączono akcję po bezczynności: ekran nie gaśnie sam (na TV nie wchodzi
     * systemowy wygaszacz), a po zadanym czasie bez interakcji przechodzimy w AOD lub czarny ekran.
     */
    private fun watchIdle() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // Powrót z AOD/czarnego ekranu liczy się jako interakcja.
                onUserInteraction()
                combine(
                    screenSettings.settings,
                    connection.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged(),
                    lastInteraction,
                ) { settings, playing, last -> Triple(settings, playing, last) }
                    .collectLatest { (settings, playing, last) ->
                        val active = playing && settings.idleAction != IdleAction.Off
                        setKeepScreenOn(active)
                        if (!active) return@collectLatest
                        val elapsed = SystemClock.elapsedRealtime() - last
                        delay(settings.idleMinutes * 60_000L - elapsed)
                        when (settings.idleAction) {
                            IdleAction.Ambient -> showAmbient()
                            IdleAction.Black -> screenOff()
                            IdleAction.Off -> Unit
                        }
                    }
            }
        }
    }

    private fun setKeepScreenOn(on: Boolean) {
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInteraction.value = SystemClock.elapsedRealtime()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        // Kanał ± na pilocie TV przełącza stacje.
        KeyEvent.KEYCODE_CHANNEL_UP -> true.also { connection.next() }
        KeyEvent.KEYCODE_CHANNEL_DOWN -> true.also { connection.previous() }
        else -> super.onKeyDown(keyCode, event)
    }

    override fun showAmbient() = AmbientActivity.start(this, AmbientActivity.Mode.Ambient)

    override fun screenOff() = AmbientActivity.start(this, AmbientActivity.Mode.Black)

    override fun updateSettings(settings: ScreenSettings) = viewModel.updateScreenSettings(settings)

    override val openScreensaverSettings: (() -> Unit)? by lazy {
        val intent = Intent(Settings.ACTION_DREAM_SETTINGS)
        if (intent.resolveActivity(packageManager) == null) {
            null
        } else {
            {
                try {
                    startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                }
            }
        }
    }
}

@AndroidEntryPoint
class MainActivity : RadioActivity() {
    @Composable
    override fun Content(state: RadioUiState) {
        PowerRadioTheme {
            RadioApp(state = state, actions = viewModel, browse = viewModel, screen = this)
        }
    }
}
