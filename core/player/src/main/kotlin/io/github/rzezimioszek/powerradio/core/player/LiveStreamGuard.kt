package io.github.rzezimioszek.powerradio.core.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.github.rzezimioszek.powerradio.core.model.Station

/**
 * Pilnuje ciągłości strumienia na żywo:
 * - po błędzie sieci/strumienia ponawia z rosnącym odstępem, przełączając na kolejny adres stacji,
 * - po dłuższej przerwie (pauza, rozmowa, wyjście z auta) łączy się na nowo, żeby wznowić „na żywo”, a nie od starego bufora.
 */
internal class LiveStreamGuard(
    private val player: Player,
    private val stationLookup: (String) -> Station?,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : Player.Listener {

    private var attempts = 0
    private var currentMediaId: String? = null
    private val silence = SilenceClock(SystemClock::elapsedRealtime)
    private var pendingRetry: Runnable? = null

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem ?: return
        val station = stationLookup(item.mediaId) ?: return
        if (!error.isRecoverable()) {
            Log.w(TAG, "Błąd nienaprawialny (${error.errorCodeName}) dla ${station.id}", error)
            return
        }
        if (attempts >= MAX_ATTEMPTS) {
            Log.w(TAG, "Poddaję się po $attempts próbach dla ${station.id}", error)
            return
        }
        val delayMs = backoffMs(attempts++)
        Log.i(TAG, "${error.errorCodeName} dla ${station.id}, próba $attempts za $delayMs ms")
        schedule(delayMs) { retry(station, behindLiveWindow = error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) }
    }

    private fun retry(station: Station, behindLiveWindow: Boolean) {
        val current = player.currentMediaItem ?: return
        // Użytkownik w międzyczasie zmienił stację albo zatrzymał odtwarzanie.
        if (current.mediaId != station.id || !player.playWhenReady) return

        if (!behindLiveWindow) {
            val nextStream = (current.streamIndex + 1) % station.streams.size
            player.replaceMediaItem(player.currentMediaItemIndex, station.toMediaItem(nextStream))
        }
        player.seekToDefaultPosition()
        player.prepare()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) attempts = 0
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem?.mediaId != currentMediaId) {
            currentMediaId = mediaItem?.mediaId
            attempts = 0
            cancelRetry()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady) {
            cancelRetry()
        } else if (player.playbackState == Player.STATE_IDLE && player.playerError != null) {
            // „Play” po błędzie, z którym się poddaliśmy: zaczynamy od nowa.
            attempts = 0
        }
        reconnectIfStale()
    }

    /** System wstrzymuje dźwięk (rozmowa, nawigacja, inna aplikacja), a `playWhenReady` zostaje włączone. */
    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = reconnectIfStale()

    private fun reconnectIfStale() {
        val silent = !player.playWhenReady || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
        val silentMs = silence.update(silent) ?: return
        if (silentMs <= RECONNECT_AFTER_PAUSE_MS || player.playbackState == Player.STATE_IDLE) return

        Log.i(TAG, "Po ${silentMs / 1000} s przerwy łączę od nowa")
        // Nowe połączenie = powrót do bieżącej chwili w eterze, bez starego bufora i starego tytułu.
        player.stop()
        val item = player.currentMediaItem
        val station = item?.let { stationLookup(it.mediaId) }
        if (item?.mediaMetadata?.track != null && station != null) {
            player.replaceMediaItem(player.currentMediaItemIndex, station.toMediaItem(item.streamIndex))
        }
        player.seekToDefaultPosition()
        player.prepare()
    }

    private fun schedule(delayMs: Long, action: () -> Unit) {
        cancelRetry()
        pendingRetry = Runnable { pendingRetry = null; action() }.also { handler.postDelayed(it, delayMs) }
    }

    private fun cancelRetry() {
        pendingRetry?.let(handler::removeCallbacks)
        pendingRetry = null
    }

    private fun PlaybackException.isRecoverable(): Boolean =
        errorCode in PlaybackException.ERROR_CODE_UNSPECIFIED until PlaybackException.ERROR_CODE_DECODER_INIT_FAILED &&
            errorCode != PlaybackException.ERROR_CODE_IO_NO_PERMISSION &&
            errorCode != PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED

    internal companion object {
        private const val TAG = "LiveStreamGuard"
        const val MAX_ATTEMPTS = 12
        const val RECONNECT_AFTER_PAUSE_MS = 30_000L

        /** 1 s, 2 s, 4 s … maksymalnie 30 s. */
        fun backoffMs(attempt: Int): Long = (1_000L shl attempt.coerceAtMost(5)).coerceAtMost(30_000L)
    }
}

/**
 * Mierzy ciszę od jej początku. Kolejne zdarzenia w trakcie (np. druga „pauza” wysłana przez auto
 * przy podłączaniu) nie zaczynają liczenia od nowa.
 */
internal class SilenceClock(private val now: () -> Long) {
    private var since: Long? = null

    /** Długość przerwy w ms, gdy właśnie się skończyła; w pozostałych przypadkach null. */
    fun update(silent: Boolean): Long? {
        if (silent) {
            if (since == null) since = now()
            return null
        }
        return since?.let { now() - it }.also { since = null }
    }
}
