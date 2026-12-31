package io.github.rzezimioszek.powerradio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rzezimioszek.powerradio.autostart.AutoStartDialog
import io.github.rzezimioszek.powerradio.screen.IdleAction
import io.github.rzezimioszek.powerradio.screen.ScreenSettings
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

@Composable
internal fun OverflowMenu(screen: ScreenActions, onOpenSettings: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var showAutoStart by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(painterResource(UiR.drawable.ic_more_vert), contentDescription = "Więcej")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("Tryb AOD") },
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_bedtime), contentDescription = null) },
            onClick = {
                expanded = false
                screen.showAmbient()
            },
        )
        DropdownMenuItem(
            text = { Text(if (screen.isTv) "Czarny ekran" else "Wyłącz ekran") },
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_power), contentDescription = null) },
            onClick = {
                expanded = false
                screen.screenOff()
            },
        )
        DropdownMenuItem(
            text = { Text("Graj po połączeniu Bluetooth…") },
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_play), contentDescription = null) },
            onClick = {
                expanded = false
                showAutoStart = true
            },
        )
        DropdownMenuItem(
            text = { Text("Ustawienia…") },
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_settings), contentDescription = null) },
            onClick = {
                expanded = false
                onOpenSettings()
            },
        )
    }
    if (showAutoStart) {
        val devices by screen.autoStartDevices.collectAsStateWithLifecycle(null)
        devices?.let { AutoStartDialog(it, screen::setAutoStartDevices, onDismiss = { showAutoStart = false }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreenSettingsDialog(settings: ScreenSettings, screen: ScreenActions, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Gotowe") } },
        title = { Text("Ustawienia") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.showCovers,
                            role = Role.Switch,
                            onValueChange = { screen.updateSettings(settings.withCovers(it)) },
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Okładki utworów")
                        Text(
                            "Szukane po wykonawcy i tytule w katalogu Apple. Po wyłączeniu widać logo stacji.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.padding(start = 12.dp))
                    Switch(checked = settings.showCovers, onCheckedChange = null)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Gdy radio gra, a ${if (screen.isTv) "pilot" else "telefon"} leży nieużywany:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.selectableGroup()) {
                    IdleAction.entries.forEach { action ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = action == settings.idleAction,
                                    onClick = { screen.updateSettings(settings.copy(idleAction = action)) },
                                    role = Role.RadioButton,
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = action == settings.idleAction, onClick = null)
                            Spacer(Modifier.padding(start = 12.dp))
                            Text(action.label)
                        }
                    }
                }
                if (settings.idleAction != IdleAction.Off) {
                    Spacer(Modifier.height(12.dp))
                    Text("Po czasie bezczynności:", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenSettings.IdleMinuteOptions.forEach { minutes ->
                            FilterChip(
                                selected = minutes == settings.idleMinutes,
                                onClick = { screen.updateSettings(settings.copy(idleMinutes = minutes)) },
                                label = { Text("$minutes min") },
                            )
                        }
                    }
                }
                screen.remoteHost?.let { RemoteHostSettings(it) }
                screen.openScreensaverSettings?.let { open ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Power Radio może też być systemowym wygaszaczem ekranu (np. podczas ładowania).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = open) { Text("Ustawienia wygaszacza…") }
                }
            }
        },
    )
}
