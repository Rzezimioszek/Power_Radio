package io.github.rzezimioszek.powerradio.screen

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.core.data.DataPreferences
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualEffect
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Co zrobić z ekranem, gdy radio gra, a nikt nie dotyka telefonu ani pilota. */
enum class IdleAction(val label: String) {
    Off("Nic — zostaw ekran systemowi"),
    Ambient("Przejdź w tryb AOD"),
    Black("Wygaś ekran (czarny)"),
}

data class ScreenSettings(
    val idleAction: IdleAction,
    val idleMinutes: Int,
    val showCovers: Boolean = true,
    /** Co widać w odtwarzaczu w miejscu okładki. */
    val visual: VisualMode = VisualMode.Cover,
) {
    val still: VisualMode get() = if (showCovers) VisualMode.Cover else VisualMode.Logo

    /** „Okładka” i „Logo stacji” to to samo ustawienie co przełącznik okładek; słupki i fala go nie ruszają. */
    fun withVisual(mode: VisualMode) = copy(visual = mode, showCovers = if (mode.isStill) mode == VisualMode.Cover else showCovers)

    /** Po zmianie samego przełącznika okładek obraz ma się z nim zgadzać. */
    fun withCovers(show: Boolean) = copy(showCovers = show).run { if (visual.isStill) copy(visual = still) else this }

    companion object {
        val IdleMinuteOptions = listOf(1, 2, 5, 10, 15, 30)
    }
}

@Singleton
class ScreenSettingsRepository @Inject constructor(
    @param:ApplicationContext context: Context,
    private val dataPreferences: DataPreferences,
) {

    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("screen") }

    // TV: po 5 min bez pilota AOD (zamiast systemowego wygaszacza, który bywa wyłączany razem z dźwiękiem).
    // Telefon: domyślnie nic — ekran gaśnie jak zwykle, a radio gra w tle.
    private val defaultAction = if (context.isTelevision()) IdleAction.Ambient else IdleAction.Off

    // Okładki zapisuje warstwa danych, bo korzysta z nich serwis odtwarzania.
    val settings: Flow<ScreenSettings> = combine(store.data, dataPreferences.coversEnabled) { prefs, covers ->
        ScreenSettings(
            idleAction = prefs[IDLE_ACTION]?.let { name -> IdleAction.entries.firstOrNull { it.name == name } } ?: defaultAction,
            idleMinutes = prefs[IDLE_MINUTES] ?: DEFAULT_MINUTES,
            showCovers = covers,
            visual = VisualMode.entries.firstOrNull { it.name == prefs[VISUAL] } ?: VisualMode.Cover,
        ).withCovers(covers)
    }

    suspend fun setIdleAction(action: IdleAction) {
        store.edit { it[IDLE_ACTION] = action.name }
    }

    suspend fun setIdleMinutes(minutes: Int) {
        store.edit { it[IDLE_MINUTES] = minutes }
    }

    suspend fun setShowCovers(show: Boolean) {
        dataPreferences.setCoversEnabled(show)
    }

    suspend fun setVisual(mode: VisualMode) {
        store.edit { it[VISUAL] = mode.name }
    }

    /** Ostatni efekt pełnoekranowy. */
    val visualEffect: Flow<VisualEffect> = store.data.map { prefs ->
        VisualEffect.entries.firstOrNull { it.name == prefs[VISUAL_EFFECT] } ?: VisualEffect.Nebula
    }

    suspend fun setVisualEffect(effect: VisualEffect) {
        store.edit { it[VISUAL_EFFECT] = effect.name }
    }

    private companion object {
        val VISUAL = stringPreferencesKey("visual")
        val VISUAL_EFFECT = stringPreferencesKey("visual_effect")
        val IDLE_ACTION = stringPreferencesKey("idle_action")
        val IDLE_MINUTES = intPreferencesKey("idle_minutes")
        const val DEFAULT_MINUTES = 5
    }
}

fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
