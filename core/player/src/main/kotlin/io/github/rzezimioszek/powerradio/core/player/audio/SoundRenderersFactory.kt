package io.github.rzezimioszek.powerradio.core.player.audio

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Standardowe odtwarzanie ExoPlayera z dołożonym [SoundProcessor]. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SoundRenderersFactory(
    context: Context,
    private val processor: SoundProcessor,
    private val tap: AudioTap,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        SoundSink(
            DefaultAudioSink.Builder(context)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(processor))
                .build(),
            processor,
            tap,
        )
}

/** Przekazuje czasy: której porcji dotyczą próbki i co właśnie słychać. */
@androidx.annotation.OptIn(UnstableApi::class)
private class SoundSink(
    sink: AudioSink,
    private val processor: SoundProcessor,
    private val tap: AudioTap,
) : ForwardingAudioSink(sink) {

    private var playing = false

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        processor.bufferTimeUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val timeUs = super.getCurrentPositionUs(sourceEnded)
        if (timeUs != AudioSink.CURRENT_POSITION_NOT_SET) tap.onPosition(timeUs, playing)
        return timeUs
    }

    override fun play() {
        playing = true
        super.play()
    }

    override fun pause() {
        playing = false
        super.pause()
        tap.clearPosition()
    }

    override fun flush() {
        super.flush()
        tap.clear()
    }
}
