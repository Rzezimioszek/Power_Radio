package io.github.rzezimioszek.powerradio.autostart

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.data.DataPreferences
import io.github.rzezimioszek.powerradio.core.player.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Włącza ostatnią stację, gdy połączy się wybrane przez użytkownika urządzenie Bluetooth (np. auto).
 * Nasłuchuje profilu A2DP, czyli chwili, w której urządzenie jest gotowe na muzykę.
 */
@AndroidEntryPoint
class BluetoothAutoStartReceiver : BroadcastReceiver() {

    @Inject lateinit var preferences: DataPreferences

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) return
        if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) != BluetoothProfile.STATE_CONNECTED) return
        val address = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)?.address ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (address in preferences.autoStartDevices.first()) AutoStart.playOnBluetooth(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

internal object AutoStart {
    private const val TAG = "AutoStart"

    /** System daje odbiorcy około 10 s i tyle samo trwa zgoda na uruchomienie serwisu z tła. */
    private const val ROUTE_TIMEOUT_MS = 6_000L
    private const val ROUTE_POLL_MS = 200L

    suspend fun playOnBluetooth(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java)
        // Bez tego radio mogłoby zagrać z głośnika telefonu, zanim dźwięk przełączy się na auto.
        val routed = withTimeoutOrNull(ROUTE_TIMEOUT_MS) {
            while (!audio.hasBluetoothOutput()) delay(ROUTE_POLL_MS)
            true
        } ?: false
        if (!routed) {
            Log.i(TAG, "Brak wyjścia dźwięku Bluetooth — nie włączam radia")
            return
        }
        // Nie przerywamy rozmowy ani muzyki z innej aplikacji.
        if (audio.mode != AudioManager.MODE_NORMAL || audio.isMusicActive) return
        play(context)
    }

    /** To samo, co przycisk Play na słuchawkach: serwis wznawia ostatnią stację z jej listą. */
    fun play(context: Context) {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(context, PlaybackService::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException (Android 12+)
            Log.w(TAG, "System nie pozwolił uruchomić odtwarzania z tła", e)
        }
    }

    private fun AudioManager.hasBluetoothOutput() =
        getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
}
