package io.github.rzezimioszek.powerradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.rzezimioszek.powerradio.core.model.Equalizer
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import io.github.rzezimioszek.powerradio.core.model.EqualizerPreset
import io.github.rzezimioszek.powerradio.core.model.EqualizerState
import io.github.rzezimioszek.powerradio.core.ui.focusHighlight
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Korektor dźwięku. Na telefonie ustawienia gotowe i suwaki; na TV same gotowe, bo dziesięć
 * suwaków pilotem byłoby męką. Zmiany słychać od razu (z opóźnieniem bufora dźwięku).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqualizerDialog(
    saved: EqualizerState,
    stationName: String?,
    isTv: Boolean,
    onChange: (EqualizerState) -> Unit,
    onDismiss: () -> Unit,
) {
    // Stan lokalny: zapis wraca z opóźnieniem i cofałby przeciągany suwak.
    var state by remember { mutableStateOf(saved) }
    var stored by remember { mutableStateOf(saved) }
    val save = {
        if (state != stored) {
            stored = state
            onChange(state)
        }
    }
    LaunchedEffect(state) {
        delay(SAVE_DELAY_MS)
        save()
    }
    val close = {
        save()
        onDismiss()
    }
    // Ruch suwakiem albo wybór ustawienia przy wyłączonym korektorze oczywiście go włącza.
    fun select(curve: EqualizerCurve) {
        state = state.withCurve(curve)
    }
    fun adjust(curve: EqualizerCurve) {
        state = state.withCurve(curve).copy(custom = curve)
    }

    AlertDialog(
        onDismissRequest = close,
        modifier = Modifier.widthIn(max = 560.dp).padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        confirmButton = { TextButton(onClick = close, Modifier.focusHighlight()) { Text("Gotowe") } },
        title = { SwitchRow("Equalizer", state.enabled) { state = state.copy(enabled = it) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EqualizerPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.enabled && preset == state.preset,
                            onClick = { select(preset.curve) },
                            label = { Text(preset.label) },
                            modifier = Modifier.focusHighlight(RoundedCornerShape(8.dp)),
                        )
                    }
                    val custom = state.custom
                    if (custom != null) {
                        FilterChip(
                            selected = state.enabled && state.preset == null,
                            onClick = { select(custom) },
                            label = { Text("Własne") },
                            modifier = Modifier.focusHighlight(RoundedCornerShape(8.dp)),
                        )
                    }
                }
                if (!isTv) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Equalizer.Bands.forEachIndexed { band, hz ->
                            BandSlider(
                                hz = hz,
                                gain = state.curve.gains[band],
                                enabled = state.enabled,
                                onGain = { adjust(state.curve.withGain(band, it)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Przedwzmocnienie: ${decibels(state.curve.preamp)}", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = state.curve.preamp,
                        onValueChange = { adjust(state.curve.copy(preamp = snap(it))) },
                        valueRange = -Equalizer.MAX_GAIN..Equalizer.MAX_GAIN,
                        modifier = Modifier.semantics { contentDescription = "Przedwzmocnienie" },
                    )
                }
                if (stationName != null) {
                    SwitchRow("Tylko dla: $stationName", state.stationOnly) { state = state.withStationOnly(it) }
                }
            }
        },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .focusHighlight(RoundedCornerShape(8.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Pionowy suwak pasma; środek toru to 0 dB. */
@Composable
private fun BandSlider(hz: Int, gain: Float, enabled: Boolean, onGain: (Float) -> Unit, modifier: Modifier = Modifier) {
    val currentOnGain by rememberUpdatedState(onGain)
    val track = MaterialTheme.colorScheme.outlineVariant
    val zero = MaterialTheme.colorScheme.outline
    val accent = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    // Telefon w poziomie: krótszy tor, żeby cały suwak był widoczny naraz.
    val height = if (LocalConfiguration.current.screenHeightDp < 480) 96.dp else 168.dp
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(short(gain), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    contentDescription = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz"
                    stateDescription = decibels(gain)
                    progressBarRangeInfo = ProgressBarRangeInfo(gain, -Equalizer.MAX_GAIN..Equalizer.MAX_GAIN)
                    setProgress { currentOnGain(snap(it)); true }
                }
                .pointerInput(Unit) {
                    val margin = 12.dp.toPx()
                    fun gainAt(y: Float): Float {
                        val t = 1 - (y - margin) / (size.height - 2 * margin)
                        return snap((t * 2 - 1) * Equalizer.MAX_GAIN)
                    }
                    awaitEachGesture {
                        // Zabieramy gest od razu, żeby okno nie przewijało się razem z suwakiem.
                        val down = awaitFirstDown()
                        down.consume()
                        currentOnGain(gainAt(down.position.y))
                        drag(down.id) {
                            it.consume()
                            currentOnGain(gainAt(it.position.y))
                        }
                    }
                },
        ) {
            val margin = 12.dp.toPx()
            val x = size.width / 2
            val middle = size.height / 2
            val y = middle - gain / Equalizer.MAX_GAIN * (middle - margin)
            val stroke = 4.dp.toPx()
            drawLine(track, Offset(x, margin), Offset(x, size.height - margin), stroke, StrokeCap.Round)
            drawLine(zero, Offset(x - 6.dp.toPx(), middle), Offset(x + 6.dp.toPx(), middle), 1.dp.toPx())
            drawLine(accent, Offset(x, middle), Offset(x, y), stroke, StrokeCap.Round)
            drawCircle(accent, 9.dp.toPx(), Offset(x, y))
        }
        Text(Equalizer.bandLabel(hz), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
    }
}

/** Co pół decybela. */
private fun snap(gain: Float) = Equalizer.coerce((gain * 2).roundToInt() / 2f)

private fun short(gain: Float): String {
    val text = if (gain % 1 == 0f) gain.toInt().toString() else String.format(Locale("pl"), "%.1f", gain)
    return if (gain > 0) "+$text" else text
}

private fun decibels(gain: Float) = "${short(gain)} dB"

private const val SAVE_DELAY_MS = 60L
