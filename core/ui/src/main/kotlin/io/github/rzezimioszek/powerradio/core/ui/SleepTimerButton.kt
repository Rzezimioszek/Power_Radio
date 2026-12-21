package io.github.rzezimioszek.powerradio.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Warianty wyłącznika czasowego w minutach. */
val SleepTimerPresets = listOf(15, 30, 45, 60, 90)

/**
 * Przycisk wyłącznika czasowego: „Wyłącznik” albo pozostały czas („32 min”);
 * kliknięcie otwiera wybór czasu.
 */
@Composable
fun SleepTimerButton(endsAt: Long?, onSet: (minutes: Int) -> Unit, modifier: Modifier = Modifier) {
    var choosing by remember { mutableStateOf(false) }
    val minutesLeft = rememberMinutesLeft(endsAt)
    TextButton(onClick = { choosing = true }, modifier = modifier.focusHighlight(RoundedCornerShape(50))) {
        Icon(painterResource(R.drawable.ic_timer), contentDescription = null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (minutesLeft == null) "Wyłącznik" else "$minutesLeft min")
    }
    if (choosing) {
        SleepTimerDialog(
            minutesLeft = minutesLeft,
            onSet = { onSet(it); choosing = false },
            onDismiss = { choosing = false },
        )
    }
}

@Composable
private fun SleepTimerDialog(minutesLeft: Long?, onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (minutesLeft != null) TextButton(onClick = { onSet(0) }, Modifier.focusHighlight()) { Text("Wyłącz wyłącznik") }
        },
        dismissButton = { TextButton(onClick = onDismiss, Modifier.focusHighlight()) { Text("Anuluj") } },
        icon = { Icon(painterResource(R.drawable.ic_timer), contentDescription = null) },
        title = { Text("Wyłącz radio za…") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (minutesLeft != null) {
                    Text(
                        "Radio ucichnie za $minutesLeft min.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SleepTimerPresets.forEach { minutes ->
                    TextButton(onClick = { onSet(minutes) }, Modifier.fillMaxWidth().focusHighlight()) {
                        Text(if (minutes < 60 || minutes % 60 != 0) "$minutes min" else "${minutes / 60} godz.")
                    }
                }
            }
        },
    )
}

/** Pozostałe minuty (zaokrąglone w górę), odświeżane co kilka sekund; null, gdy wyłącznik nie działa. */
@Composable
private fun rememberMinutesLeft(endsAt: Long?): Long? {
    val left by produceState<Long?>(initialValue = endsAt?.let(::minutesUntil), endsAt) {
        while (endsAt != null) {
            value = minutesUntil(endsAt)
            delay(5_000)
        }
        value = null
    }
    return left
}

private fun minutesUntil(endsAt: Long): Long =
    ((endsAt - System.currentTimeMillis() + 59_999) / 60_000).coerceAtLeast(1)
