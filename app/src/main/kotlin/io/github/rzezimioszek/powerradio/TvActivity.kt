package io.github.rzezimioszek.powerradio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.ui.PowerRadioTheme
import io.github.rzezimioszek.powerradio.ui.tv.TvRadioApp
import androidx.compose.material3.LocalContentColor as MobileContentColor
import androidx.compose.material3.MaterialTheme as MobileTheme

/** Wejście z ekranu głównego Google TV (LEANBACK_LAUNCHER): interfejs pod pilota. */
@AndroidEntryPoint
class TvActivity : RadioActivity() {
    override val isTv = true

    @Composable
    override fun Content(state: RadioUiState) {
        // Ciemny motyw bez kolorów dynamicznych — TV nie ma tapety, a ciemne tło nie razi w pokoju.
        PowerRadioTheme(darkTheme = true, dynamicColor = false) {
            val mobile = MobileTheme.colorScheme
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = mobile.primary,
                    onPrimary = mobile.onPrimary,
                    background = mobile.background,
                    onBackground = mobile.onBackground,
                    surface = mobile.surface,
                    onSurface = mobile.onSurface,
                    surfaceVariant = mobile.surfaceVariant,
                    onSurfaceVariant = mobile.onSurfaceVariant,
                ),
            ) {
                // Bez Surface trzeba jawnie podać kolor treści obu bibliotekom (TV i mobilnej).
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    MobileContentColor provides mobile.onBackground,
                ) {
                    TvRadioApp(state = state, actions = viewModel, browse = viewModel, screen = this)
                }
            }
        }
    }
}
