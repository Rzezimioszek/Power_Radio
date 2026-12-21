package io.github.rzezimioszek.powerradio.screen

import android.service.dreams.DreamService
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.ui.AmbientDisplay
import io.github.rzezimioszek.powerradio.playback.PlaybackConnection
import javax.inject.Inject

/**
 * Wygaszacz ekranu „Power Radio”: ten sam widok co tryb AOD. System uruchamia go sam
 * (TV po bezczynności, telefon podczas ładowania lub w stacji dokującej), jeśli użytkownik
 * wybierze go w ustawieniach wygaszacza.
 *
 * DreamService nie jest aktywnością, więc cykl życia i stan dla Compose dostarczamy ręcznie.
 */
@AndroidEntryPoint
class AmbientDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    @Inject lateinit var connection: PlaybackConnection

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false // dotknięcie lub klawisz kończy wygaszacz
        isFullscreen = true
        isScreenBright = false
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        setContentView(
            ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@AmbientDreamService)
                setViewTreeSavedStateRegistryOwner(this@AmbientDreamService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    val nowPlaying by connection.nowPlaying.collectAsStateWithLifecycle()
                    AmbientDisplay(nowPlaying)
                }
            },
        )
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDreamingStopped() {
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }
}
