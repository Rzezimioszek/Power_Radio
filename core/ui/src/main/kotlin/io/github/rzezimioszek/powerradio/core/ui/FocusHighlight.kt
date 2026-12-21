package io.github.rzezimioszek.powerradio.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Wyraźny fokus dla pilota TV: powiększenie i obwódka w kolorze akcentu. Na ekranie dotykowym
 * przyciski nie dostają fokusu, więc na telefonie nic się nie zmienia.
 */
fun Modifier.focusHighlight(shape: Shape = CircleShape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.12f else 1f, label = "focusScale")
    val color = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
    onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(3.dp, color, shape)
}
