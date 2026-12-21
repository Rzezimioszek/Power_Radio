package io.github.rzezimioszek.powerradio.core.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player

/**
 * Wyłącznik czasowy: po zadanym czasie wycisza radio przez [FADE_MS] i zatrzymuje odtwarzanie.
 * Działa w serwisie, więc odlicza także przy zgaszonym ekranie i zamkniętej aplikacji.
 *
 * Ręczna pauza odwołuje wyłącznik (nie ma już czego wyłączać).
 */
internal class SleepTimer(
    private val player: Player,
    /** Wywoływane przy każdej zmianie: czas zakończenia (ms od epoki) albo null, gdy wyłączony. */
    private val onChanged: (endsAtMillis: Long?) -> Unit,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : Player.Listener {

    private var endsAtElapsed: Long? = null
    private var fading = false

    /** Czas zakończenia (ms od epoki) albo null. */
    var endsAtMillis: Long? = null
        private set

    private val tick = object : Runnable {
        override fun run() {
            val end = endsAtElapsed ?: return
            val left = end - SystemClock.elapsedRealtime()
            when {
                left <= 0 -> finish()
                left <= FADE_MS -> {
                    fading = true
                    player.volume = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
                    handler.postDelayed(this, FADE_STEP_MS)
                }
                else -> handler.postDelayed(this, (left - FADE_MS).coerceAtMost(CHECK_MS))
            }
        }
    }

    /** Ustawia wyłącznik na [minutes] minut od teraz (0 = wyłącz). */
    fun set(minutes: Int) {
        reset()
        if (minutes > 0) {
            val duration = minutes * 60_000L
            endsAtElapsed = SystemClock.elapsedRealtime() + duration
            endsAtMillis = System.currentTimeMillis() + duration
            handler.post(tick)
        }
        onChanged(endsAtMillis)
    }

    /** Kolejny wariant z [PRESETS] — dla przycisku w powiadomieniu i w Android Auto. */
    fun cycle() {
        val end = endsAtElapsed
        val leftMinutes = if (end == null) 0 else ((end - SystemClock.elapsedRealtime()) / 60_000L).toInt()
        // Następny wariant dłuższy niż to, co zostało; po ostatnim — wyłączenie.
        set(PRESETS.firstOrNull { it > leftMinutes } ?: 0)
    }

    private fun finish() {
        handler.removeCallbacks(tick)
        endsAtElapsed = null
        endsAtMillis = null
        // Najpierw pauza, potem przywrócenie głośności — inaczej słychać ułamek sekundy na pełno.
        player.pause()
        fading = false
        player.volume = 1f
        onChanged(null)
    }

    private fun reset() {
        handler.removeCallbacks(tick)
        endsAtElapsed = null
        endsAtMillis = null
        if (fading) {
            fading = false
            player.volume = 1f
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && endsAtElapsed != null && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            reset()
            onChanged(null)
        }
    }

    fun release() = handler.removeCallbacks(tick)

    companion object {
        /** Warianty wyboru w aplikacji i kolejne kroki przycisku w powiadomieniu. */
        val PRESETS = listOf(15, 30, 45, 60, 90)
        const val FADE_MS = 30_000L
        private const val FADE_STEP_MS = 500L
        private const val CHECK_MS = 60_000L
    }
}
