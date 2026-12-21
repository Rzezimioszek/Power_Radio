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
import kotlinx.coroutines.flow.Flow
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
) {
    companion object {
        val IdleMinuteOptions = listOf(1, 2, 5, 10, 15, 30)
    }
}

@Singleton
class ScreenSettingsRepository @Inject constructor(@param:ApplicationContext context: Context) {

    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("screen") }

    // TV: po 5 min bez pilota AOD (zamiast systemowego wygaszacza, który bywa wyłączany razem z dźwiękiem).
    // Telefon: domyślnie nic — ekran gaśnie jak zwykle, a radio gra w tle.
    private val defaultAction = if (context.isTelevision()) IdleAction.Ambient else IdleAction.Off

    val settings: Flow<ScreenSettings> = store.data.map { prefs ->
        ScreenSettings(
            idleAction = prefs[IDLE_ACTION]?.let { name -> IdleAction.entries.firstOrNull { it.name == name } } ?: defaultAction,
            idleMinutes = prefs[IDLE_MINUTES] ?: DEFAULT_MINUTES,
        )
    }

    suspend fun setIdleAction(action: IdleAction) {
        store.edit { it[IDLE_ACTION] = action.name }
    }

    suspend fun setIdleMinutes(minutes: Int) {
        store.edit { it[IDLE_MINUTES] = minutes }
    }

    private companion object {
        val IDLE_ACTION = stringPreferencesKey("idle_action")
        val IDLE_MINUTES = intPreferencesKey("idle_minutes")
        const val DEFAULT_MINUTES = 5
    }
}

fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
