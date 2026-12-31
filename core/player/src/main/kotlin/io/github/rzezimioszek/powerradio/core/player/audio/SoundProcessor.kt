package io.github.rzezimioszek.powerradio.core.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import java.nio.ByteBuffer

/**
 * Wpięty w tor dźwięku ExoPlayera: korektor, a za nim podgląd dla wizualizacji.
 * Jest aktywny zawsze — włączenie korektora w trakcie grania nie może przerwać strumienia.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SoundProcessor(private val tap: AudioTap) : BaseAudioProcessor() {

    /** null = korektor wyłączony. */
    @Volatile var curve: EqualizerCurve? = null
        set(value) {
            field = value
            filter?.target = value
        }

    /** Czas odtwarzania porcji, którą sink właśnie przekazuje (ustawia [SoundSink]). */
    var bufferTimeUs = 0L

    @Volatile private var filter: EqualizerFilter? = null
    private var samples = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val output = replaceOutputBuffer(bytes)
        val filter = filter
        val watched = tap.isWatched
        if (filter == null || (curve == null && !filter.isActive && !watched)) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        val count = bytes / 2
        val channels = inputAudioFormat.channelCount
        if (samples.size < count) samples = FloatArray(count)
        for (i in 0 until count) samples[i] = inputBuffer.short / FULL_SCALE
        val frames = count / channels
        filter.process(samples, frames)
        if (watched) tap.write(samples, frames, channels, bufferTimeUs, inputAudioFormat.sampleRate)
        for (i in 0 until count) output.putShort((samples[i] * FULL_SCALE).toInt().coerceIn(-32_768, 32_767).toShort())
        output.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        filter = EqualizerFilter(inputAudioFormat.sampleRate, inputAudioFormat.channelCount).also {
            it.target = curve
            it.reset()
        }
        tap.clear()
    }

    override fun onReset() {
        filter = null
        samples = FloatArray(0)
        tap.clear()
    }

    private companion object {
        const val FULL_SCALE = 32_768f
    }
}
