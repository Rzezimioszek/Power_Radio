package io.github.rzezimioszek.powerradio.autostart

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private data class PairedDevice(val address: String, val name: String)

/** Wybór sparowanych urządzeń Bluetooth, po których połączeniu radio samo zaczyna grać. */
@Composable
internal fun AutoStartDialog(selected: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.canReadBluetooth()) }
    var denied by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf(if (allowed) context.pairedDevices(selected) else emptyList()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        denied = !granted
        if (granted) devices = context.pairedDevices(selected)
    }
    // Powrót z ustawień systemu: zgoda lub lista urządzeń mogły się zmienić.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = context.canReadBluetooth()
        if (allowed) devices = context.pairedDevices(selected)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Gotowe") } },
        title = { Text("Graj po połączeniu Bluetooth") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Gdy połączy się zaznaczone urządzenie, np. auto, radio samo włączy ostatnią stację.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                when {
                    !allowed -> {
                        Text(
                            if (denied) {
                                "Bez zgody nie zobaczę Twoich urządzeń. Możesz ją włączyć w ustawieniach aplikacji: Uprawnienia → Urządzenia w pobliżu."
                            } else {
                                "Aby pokazać sparowane urządzenia, potrzebna jest zgoda na dostęp do urządzeń w pobliżu."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!denied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            TextButton(onClick = { request.launch(Manifest.permission.BLUETOOTH_CONNECT) }) { Text("Pokaż urządzenia") }
                        }
                    }
                    devices.isEmpty() -> Text(
                        "Brak sparowanych urządzeń. Włącz Bluetooth i sparuj telefon z autem lub głośnikiem.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> devices.forEach { device ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = device.address in selected,
                                    role = Role.Checkbox,
                                    onValueChange = { on -> onChange(if (on) selected + device.address else selected - device.address) },
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = device.address in selected, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(device.name)
                        }
                    }
                }
            }
        },
    )
}

private fun Context.canReadBluetooth() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
    ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

/** Sparowane urządzenia audio (bez zegarków i klawiatur) oraz wszystkie już wybrane. */
@SuppressLint("MissingPermission") // wywoływane tylko po [canReadBluetooth]
private fun Context.pairedDevices(selected: Set<String>): List<PairedDevice> {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return adapter.bondedDevices.orEmpty()
        .filter { device ->
            val type = device.bluetoothClass?.majorDeviceClass
            device.address in selected || type == null ||
                type == BluetoothClass.Device.Major.AUDIO_VIDEO || type == BluetoothClass.Device.Major.UNCATEGORIZED
        }
        .map { PairedDevice(it.address, it.name ?: it.address) }
        .sortedBy { it.name.lowercase() }
}
