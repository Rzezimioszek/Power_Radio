package io.github.rzezimioszek.powerradio.core.ui.visual

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import io.github.rzezimioszek.powerradio.core.model.WaveformSource

/** Co pokazać w miejscu okładki. */
enum class VisualMode(val label: String) {
    Cover("Okładka"),
    Logo("Logo stacji"),
    Bars("Słupki"),
    Scope("Fala"),
    ;

    /** Obraz nieruchomy, bez wizualizacji. */
    val isStill: Boolean get() = this == Cover || this == Logo

    /** Kolejny po dotknięciu: [still] (okładka albo logo, jak wybrano) → słupki → fala. */
    fun next(still: VisualMode) = when (this) {
        Cover, Logo -> Bars
        Bars -> Scope
        Scope -> still
    }
}

/** Słupki widma ze szczytami albo oscyloskop. Rysuje tylko na widocznym ekranie. */
@Composable
fun VisualizerView(
    mode: VisualMode,
    source: WaveformSource,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 20,
) {
    val analyzer = remember(source, barCount) { SpectrumAnalyzer(source, barCount) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(analyzer, isPlaying) {
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            // Przy ekranach 120 Hz wystarczy co druga klatka.
            if (last != 0L && now - last < MIN_FRAME_NANOS) continue
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            val moving = analyzer.update(dt)
            frame = now
            if (!moving && !isPlaying) break // po pauzie słupki opadły — nie ma czego animować
        }
    }
    val low = MaterialTheme.colorScheme.primary
    val peak = MaterialTheme.colorScheme.onSurface
    val high = lerp(low, Color(0xFFFFD54F), 0.75f)
    val path = remember { Path() }
    Canvas(modifier) {
        frame // odczyt stanu: każda klatka odrysowuje tylko ten element
        if (mode == VisualMode.Scope) drawScope(analyzer, path, low, high) else drawBars(analyzer, low, high, peak)
    }
}

private fun DrawScope.drawBars(analyzer: SpectrumAnalyzer, low: Color, high: Color, peak: Color) {
    val slot = size.width / analyzer.barCount
    val width = slot * 0.72f
    val peakHeight = (size.height * 0.015f).coerceAtLeast(2.dp.toPx())
    val room = size.height - peakHeight * 2
    val brush = Brush.verticalGradient(listOf(high, low), startY = 0f, endY = size.height)
    val corner = CornerRadius(width / 6)
    for (bar in 0 until analyzer.barCount) {
        val x = slot * bar + (slot - width) / 2
        val height = (analyzer.bars[bar] * room).coerceAtLeast(peakHeight)
        drawRoundRect(brush, Offset(x, size.height - height), Size(width, height), corner)
        val top = size.height - analyzer.peaks[bar] * room - peakHeight * 2
        if (analyzer.peaks[bar] > 0.01f) drawRect(peak, Offset(x, top), Size(width, peakHeight))
    }
}

private fun DrawScope.drawScope(analyzer: SpectrumAnalyzer, path: Path, low: Color, high: Color) {
    val wave = analyzer.wave
    val start = triggerIndex(wave)
    val points = SCOPE_SAMPLES / SCOPE_STEP
    path.rewind()
    for (i in 0 until points) {
        val x = size.width * i / (points - 1)
        // Średnia sąsiednich próbek: samo pomijanie dawałoby fałszywe ząbki.
        var sample = 0f
        for (k in 0 until SCOPE_STEP) sample += wave[start + i * SCOPE_STEP + k]
        val y = size.height / 2 * (1 - (sample / SCOPE_STEP * 0.95f).coerceIn(-1f, 1f))
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val brush = Brush.horizontalGradient(listOf(low, high, low))
    drawPath(path, brush, alpha = 0.25f, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, brush, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Start od przejścia przez zero w górę — inaczej fala skakałaby na boki co klatkę. */
internal fun triggerIndex(wave: FloatArray): Int {
    for (i in 1 until wave.size - SCOPE_SAMPLES) if (wave[i - 1] < 0 && wave[i] >= 0) return i
    return 0
}

private const val MIN_FRAME_NANOS = 12_000_000L
internal const val SCOPE_SAMPLES = 1_024
private const val SCOPE_STEP = 4
