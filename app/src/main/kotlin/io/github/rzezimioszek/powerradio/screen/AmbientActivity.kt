package io.github.rzezimioszek.powerradio.screen

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.ui.AmbientDisplay
import io.github.rzezimioszek.powerradio.core.ui.BlackScreen
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import javax.inject.Inject

/**
 * Pełnoekranowe tryby „nocne”:
 * - [Mode.Ambient] — zegar i to, co gra, przygaszone, z ochroną przed wypaleniem; ekran nie gaśnie
 *   i (na telefonie) pokazuje się też nad ekranem blokady.
 * - [Mode.Black] — nic nie świeci. Na telefonie ekran gaśnie potem sam po czasie systemowym
 *   (radio gra dalej), na TV czarny obraz zostaje, bo zgaszenie TV zwykle usypia też dźwięk.
 *
 * Dotknięcie lub klawisz pilota wraca do aplikacji; klawisze multimediów i głośności działają dalej.
 */
@AndroidEntryPoint
class AmbientActivity : ComponentActivity() {

    enum class Mode { Ambient, Black }

    @Inject lateinit var connection: PlaybackConnection

    private val mode: Mode
        get() = intent.getStringExtra(EXTRA_MODE)?.let { name -> Mode.entries.firstOrNull { it.name == name } } ?: Mode.Ambient

    val isBlack: Boolean get() = mode == Mode.Black

    private val isTv by lazy { isTelevision() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyWindowMode()
        setContent {
            val exit = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { finish() } }
            when (mode) {
                Mode.Ambient -> {
                    val nowPlaying by connection.nowPlaying.collectAsStateWithLifecycle()
                    AmbientDisplay(nowPlaying, exit)
                }
                Mode.Black -> BlackScreen(
                    hint = if (isTv) {
                        "Radio gra dalej. Naciśnij dowolny przycisk pilota, aby wrócić."
                    } else {
                        "Radio gra dalej. Ekran zgaśnie sam albo naciśnij przycisk zasilania."
                    },
                    modifier = exit,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun applyWindowMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).run {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        // AOD (i czarny ekran na TV) ma świecić do odwołania; czarny ekran na telefonie — nie.
        if (mode == Mode.Ambient || isTv) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = if (mode == Mode.Ambient) AMBIENT_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
        }
        // AOD po zablokowaniu telefonu zostaje nad ekranem blokady (pokazuje tylko zegar i stację).
        val showWhenLocked = mode == Mode.Ambient
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(showWhenLocked)
        } else if (showWhenLocked) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    override fun onStop() {
        super.onStop()
        // Czarny ekran spełnił zadanie, gdy ekran zgasł — po odblokowaniu ma być zwykła aplikacja.
        if (mode == Mode.Black && !isChangingConfigurations) finish()
    }

    // Klawisze obsługujemy w onKeyDown/onKeyUp: ekran nie ma elementów z fokusem, więc trafiają tutaj.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        if (keyCode in PassThroughKeys) super.onKeyDown(keyCode, event) else true

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode in PassThroughKeys) return super.onKeyUp(keyCode, event)
        when (keyCode) {
            // Kanał ± na pilocie przełącza stację bez wychodzenia z trybu.
            KeyEvent.KEYCODE_CHANNEL_UP -> connection.next()
            KeyEvent.KEYCODE_CHANNEL_DOWN -> connection.previous()
            else -> finish()
        }
        return true
    }

    companion object {
        private const val EXTRA_MODE = "mode"

        /** Na OLED prawie zgaszony ekran, ale zegar wciąż czytelny w ciemnym pokoju. */
        private const val AMBIENT_BRIGHTNESS = 0.02f

        /** Trafiają do systemu, a stamtąd do sesji multimediów lub regulacji głośności. */
        private val PassThroughKeys = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER,
        )

        fun start(context: Context, mode: Mode) {
            context.startActivity(
                Intent(context, AmbientActivity::class.java)
                    .putExtra(EXTRA_MODE, mode.name)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }
}
