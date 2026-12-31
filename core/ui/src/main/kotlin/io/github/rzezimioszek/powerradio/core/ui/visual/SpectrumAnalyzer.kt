package io.github.rzezimioszek.powerradio.core.ui.visual

import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Widmo i kształt fali do rysowania. Słupki rosną od razu, a opadają powoli; szczyty chwilę
 * wiszą i spadają coraz szybciej — tempo zależy od czasu, nie od liczby klatek.
 */
internal class SpectrumAnalyzer(private val source: WaveformSource, val barCount: Int = 24) {

    /** Ostatnie próbki, −1…1. */
    val wave = FloatArray(SIZE)

    /** Wysokości słupków i ich szczytów, 0…1. */
    val bars = FloatArray(barCount)
    val peaks = FloatArray(barCount)

    /** Wygładzony poziom basu i całości, 0…1. */
    var bass = 0f
        private set
    var level = 0f
        private set

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val hold = FloatArray(barCount)
    private val fall = FloatArray(barCount)
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }

    /** Wczytuje bieżący dźwięk; [dt] to sekundy od poprzedniej klatki. False, gdy cisza i wszystko opadło. */
    fun update(dt: Float): Boolean {
        val rate = source.read(wave)
        if (rate > 0) {
            for (i in 0 until SIZE) {
                re[i] = wave[i] * window[i]
                im[i] = 0f
            }
            fft(re, im)
        }
        var moving = rate > 0
        for (bar in 0 until barCount) {
            val target = if (rate > 0) barHeight(bar, rate) else 0f
            bars[bar] = maxOf(target, bars[bar] - BAR_FALL * dt)
            if (bars[bar] >= peaks[bar]) {
                peaks[bar] = bars[bar]
                hold[bar] = PEAK_HOLD_S
                fall[bar] = 0f
            } else if (hold[bar] > 0) {
                hold[bar] -= dt
            } else {
                fall[bar] += PEAK_GRAVITY * dt
                peaks[bar] = maxOf(bars[bar], peaks[bar] - fall[bar] * dt)
            }
            if (peaks[bar] > 0f) moving = true
        }
        val smooth = 1 - 0.5f.pow(dt / SMOOTH_HALF_S)
        val bassBars = maxOf(1, barCount / 5)
        bass += (bars.averageOf(0, bassBars) - bass) * smooth
        level += (bars.averageOf(0, barCount) - level) * smooth
        return moving
    }

    private fun FloatArray.averageOf(from: Int, to: Int): Float {
        var sum = 0f
        for (i in from until to) sum += this[i]
        return sum / (to - from)
    }

    private fun barHeight(bar: Int, rate: Int): Float {
        val from = edge(bar, rate) * SIZE / rate
        val to = edge(bar + 1, rate) * SIZE / rate
        // Najgłośniejszy prążek w paśmie; w basie pasmo bywa węższe niż jeden prążek.
        var power = magnitude((from + to) / 2)
        for (bin in from.toInt() + 1..to.toInt()) power = maxOf(power, magnitude(bin.toFloat()))
        val hz = (from + to) / 2 * rate / SIZE
        // Muzyka naturalnie cichnie ku górze; łagodne wyrównanie, żeby wysokie słupki też żyły.
        val db = 20 * log10(power + 1e-6f) + TILT_DB_PER_DECADE * log10(hz / 100f)
        return ((db - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0f, 1f)
    }

    /** Granice słupków rozłożone logarytmicznie, jak słyszy ucho. */
    private fun edge(bar: Int, rate: Int): Float {
        val top = minOf(MAX_HZ, rate * 0.45f)
        return MIN_HZ * (top / MIN_HZ).pow(bar.toFloat() / barCount)
    }

    /** Amplituda sinusa (1 = pełna skala) między sąsiednimi prążkami. */
    private fun magnitude(bin: Float): Float {
        val i = bin.toInt().coerceIn(0, SIZE / 2 - 2)
        val t = (bin - i).coerceIn(0f, 1f)
        return (length(i) * (1 - t) + length(i + 1) * t) * 4 / SIZE
    }

    private fun length(i: Int) = sqrt(re[i] * re[i] + im[i] * im[i])

    companion object {
        const val SIZE = 2_048
        private const val MIN_HZ = 40f
        private const val MAX_HZ = 16_000f
        private const val FLOOR_DB = -62f
        private const val CEILING_DB = -3f
        private const val TILT_DB_PER_DECADE = 8f
        private const val BAR_FALL = 1.6f
        private const val PEAK_HOLD_S = 0.35f
        private const val PEAK_GRAVITY = 1.8f
        private const val SMOOTH_HALF_S = 0.06f

        private val Cos = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
        private val Sin = FloatArray(SIZE / 2) { sin(2 * PI * it / SIZE).toFloat() }

        /** Szybka transformata Fouriera w miejscu (radix-2, długość [SIZE]). */
        internal fun fft(re: FloatArray, im: FloatArray) {
            var j = 0
            for (i in 1 until SIZE) {
                var bit = SIZE shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j or bit
                if (i < j) {
                    re[i] = re[j].also { re[j] = re[i] }
                    im[i] = im[j].also { im[j] = im[i] }
                }
            }
            var length = 2
            while (length <= SIZE) {
                val half = length / 2
                val step = SIZE / length
                for (start in 0 until SIZE step length) {
                    for (k in 0 until half) {
                        val c = Cos[k * step]
                        val s = -Sin[k * step]
                        val a = start + k
                        val b = a + half
                        val x = re[b] * c - im[b] * s
                        val y = re[b] * s + im[b] * c
                        re[b] = re[a] - x
                        im[b] = im[a] - y
                        re[a] += x
                        im[a] += y
                    }
                }
                length *= 2
            }
        }
    }
}
