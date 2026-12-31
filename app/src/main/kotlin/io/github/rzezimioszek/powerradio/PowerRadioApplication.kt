package io.github.rzezimioszek.powerradio

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.rzezimioszek.powerradio.remote.RemoteServer
import io.github.rzezimioszek.powerradio.screen.AppScreens
import javax.inject.Inject

@HiltAndroidApp
class PowerRadioApplication : Application() {

    @Inject lateinit var screens: AppScreens
    @Inject lateinit var remoteServer: RemoteServer

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(screens)
        remoteServer.start()
    }
}
