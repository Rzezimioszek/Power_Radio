package io.github.rzezimioszek.powerradio.core.ui.visual

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import io.github.rzezimioszek.powerradio.core.ui.R
import io.github.rzezimioszek.powerradio.core.ui.focusHighlight

/** Wybór: okładka, samo logo, słupki, fala albo efekty na pełnym ekranie. */
@Composable
fun VisualizerButton(mode: VisualMode, onMode: (VisualMode) -> Unit, onFullscreen: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { expanded = true }, modifier = Modifier.focusHighlight()) {
            Icon(
                painterResource(R.drawable.ic_visualizer),
                contentDescription = "Wizualizacja",
                tint = if (mode.isStill) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VisualMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { RadioButton(selected = option == mode, onClick = null) },
                    onClick = {
                        expanded = false
                        onMode(option)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Pełny ekran") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_visualizer), contentDescription = null) },
                onClick = {
                    expanded = false
                    onFullscreen()
                },
            )
        }
    }
}
