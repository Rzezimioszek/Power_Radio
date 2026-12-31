package io.github.rzezimioszek.powerradio.screen

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.github.rzezimioszek.powerradio.TvActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Które ekrany aplikacji są widoczne — potrzebne, gdy telewizorem steruje telefon. */
@Singleton
class AppScreens @Inject constructor() : Application.ActivityLifecycleCallbacks {

    private val started = mutableListOf<Activity>()

    private val _top = MutableStateFlow<Activity?>(null)
    /** Widoczna aktywność na wierzchu; null, gdy aplikacja jest w tle. */
    val top: StateFlow<Activity?> = _top.asStateFlow()

    private val _isTvUi = MutableStateFlow(false)
    /** Aplikacja działa z interfejsem telewizora. */
    val isTvUi: StateFlow<Boolean> = _isTvUi.asStateFlow()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is TvActivity) _isTvUi.value = true
    }

    override fun onActivityStarted(activity: Activity) = moveToTop(activity)

    override fun onActivityResumed(activity: Activity) = moveToTop(activity)

    override fun onActivityStopped(activity: Activity) {
        started -= activity
        _top.value = started.lastOrNull()
    }

    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun moveToTop(activity: Activity) {
        started -= activity
        started += activity
        _top.value = activity
    }
}
