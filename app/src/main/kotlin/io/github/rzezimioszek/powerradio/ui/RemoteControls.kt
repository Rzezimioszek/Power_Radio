package io.github.rzezimioszek.powerradio.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import io.github.rzezimioszek.powerradio.core.ui.SoundControls
import io.github.rzezimioszek.powerradio.core.ui.visual.VisualEffect
import io.github.rzezimioszek.powerradio.remote.RemoteClient
import io.github.rzezimioszek.powerradio.remote.RemoteMessage
import io.github.rzezimioszek.powerradio.remote.RemoteServer
import io.github.rzezimioszek.powerradio.remote.RemoteStatus
import io.github.rzezimioszek.powerradio.remote.RemoteTv
import io.github.rzezimioszek.powerradio.remote.TvScreen
import io.github.rzezimioszek.powerradio.remote.TvState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

/** Sterowany telewizor albo null, gdy telefon steruje sam sobą. */
@Composable
internal fun ScreenActions.connectedTv(): RemoteStatus.Connected? {
    val status by (remote ?: return null).status.collectAsStateWithLifecycle()
    return status as? RemoteStatus.Connected
}

/** Wybór urządzenia, na którym gra radio. */
@Composable
internal fun RemoteButton(remote: RemoteClient, modifier: Modifier = Modifier) {
    val status by remote.status.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier) {
        Icon(
            painterResource(UiR.drawable.ic_tv),
            contentDescription = "Steruj telewizorem",
            tint = if (status is RemoteStatus.Connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (open) DevicesDialog(remote, status, onDismiss = { open = false })
}

/** Pasek „Sterujesz: …” z głośnością telewizora. */
@Composable
internal fun RemoteBar(remote: RemoteClient, modifier: Modifier = Modifier) {
    val status by remote.status.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val current = status
    val label = when (current) {
        is RemoteStatus.Connected -> "Sterujesz: ${current.name}"
        is RemoteStatus.Connecting -> "Łączenie z „${current.name}”…"
        else -> return
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { open = true }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(UiR.drawable.ic_tv), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            (current as? RemoteStatus.Connected)?.tv?.let { VolumeControl(it.volume, remote, Modifier.weight(1f)) }
        }
    }
    if (open) DevicesDialog(remote, current, onDismiss = { open = false })
}

@Composable
private fun VolumeControl(volume: Int?, remote: RemoteClient, modifier: Modifier) {
    if (volume == null) {
        // Telewizor sam zarządza głośnością (np. przez HDMI): zostają kroki.
        Row(modifier, horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { remote.send(RemoteMessage.VolumeStep(up = false)) }) { Text("Ciszej") }
            TextButton(onClick = { remote.send(RemoteMessage.VolumeStep(up = true)) }) { Text("Głośniej") }
        }
        return
    }
    // Podczas przeciągania rządzi palec; potem chwilę czekamy, aż telewizor potwierdzi nową wartość.
    var dragged by remember { mutableStateOf<Int?>(null) }
    var released by remember { mutableStateOf(false) }
    LaunchedEffect(released, volume) {
        if (released) {
            if (volume != dragged) delay(1_500)
            dragged = null
            released = false
        }
    }
    Slider(
        value = (dragged ?: volume).toFloat(),
        onValueChange = {
            val percent = it.roundToInt()
            released = false
            if (percent != dragged) remote.send(RemoteMessage.Volume(percent))
            dragged = percent
        },
        onValueChangeFinished = { released = true },
        valueRange = 0f..100f,
        modifier = modifier.semantics { contentDescription = "Głośność telewizora" },
    )
}

/** Prośba o kod i komunikaty o połączeniu — w jednym miejscu, niezależnie od otwartego ekranu. */
@Composable
internal fun RemoteMessages(remote: RemoteClient) {
    val context = LocalContext.current
    LaunchedEffect(remote) { remote.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    val status by remote.status.collectAsStateWithLifecycle()
    (status as? RemoteStatus.EnterCode)?.let { CodeDialog(it, remote::enterCode, onCancel = remote::disconnect) }
}

@Composable
private fun DevicesDialog(remote: RemoteClient, status: RemoteStatus, onDismiss: () -> Unit) {
    // Po nawiązaniu połączenia okno nie jest już potrzebne.
    var wasConnecting by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        if (status is RemoteStatus.Connecting || status is RemoteStatus.EnterCode) wasConnecting = true
        if (status is RemoteStatus.Connected && wasConnecting) onDismiss()
    }
    if (status is RemoteStatus.EnterCode) return // okno z kodem pokazuje RemoteMessages
    val tvs by remote.tvs.collectAsStateWithLifecycle(emptyList())
    var address by rememberSaveable { mutableStateOf<String?>(null) }
    var wrongAddress by remember { mutableStateOf(false) }
    val connect = { text: String -> if (remote.connect(text)) address = null else wrongAddress = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } },
        title = { Text("Gdzie ma grać radio?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DeviceRow("Ten telefon", if (status is RemoteStatus.Connected) "Telewizor będzie grał dalej" else null, selected = status is RemoteStatus.Off) {
                    remote.disconnect()
                    onDismiss()
                }
                tvs.forEach { tv ->
                    val connected = status is RemoteStatus.Connected && status.name == tv.name
                    val note = when {
                        connected -> "Połączono"
                        status is RemoteStatus.Connecting && status.name == tv.name -> "Łączenie…"
                        !tv.isOnline -> "Niewidoczny w sieci — otwórz tam Power Radio"
                        tv.isPaired -> "Sparowany"
                        else -> "Nowy — poprosi o kod"
                    }
                    DeviceRow(tv.name, note, connected, onForget = if (tv.isPaired) ({ forget(remote, tv, connected) }) else null) {
                        if (!connected) remote.connect(tv)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Szukam telewizorów. Otwórz na telewizorze Power Radio (od wersji 1.2) w tej samej sieci Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val typed = address
                if (typed == null) {
                    TextButton(onClick = { address = "" }) { Text("Wpisz adres…") }
                } else {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = {
                            address = it
                            wrongAddress = false
                        },
                        label = { Text("Adres z ustawień na telewizorze") },
                        placeholder = { Text("192.168.1.20") },
                        isError = wrongAddress,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { connect(typed) }),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    TextButton(onClick = { connect(typed) }, enabled = typed.isNotBlank()) { Text("Połącz") }
                }
            }
        },
    )
}

private fun forget(remote: RemoteClient, tv: RemoteTv, connected: Boolean) {
    if (connected) remote.disconnect()
    remote.forget(tv)
}

@Composable
private fun DeviceRow(name: String, note: String?, selected: Boolean, onForget: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onForget != null) {
            IconButton(onClick = onForget) { Icon(painterResource(UiR.drawable.ic_close), contentDescription = "Zapomnij: $name") }
        }
    }
}

@Composable
private fun CodeDialog(status: RemoteStatus.EnterCode, onCode: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember(status.attemptsLeft) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val ready = code.length == CODE_LENGTH && !status.isChecking
    AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = { TextButton(onClick = { onCode(code) }, enabled = ready) { Text("Połącz") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Anuluj") } },
        title = { Text("Kod z telewizora") },
        text = {
            Column {
                Text("Wpisz kod, który pokazuje „${status.name}”. Wystarczy raz.")
                OutlinedTextField(
                    value = code,
                    onValueChange = { text -> code = text.filter { it in '0'..'9' }.take(CODE_LENGTH) },
                    singleLine = true,
                    isError = status.attemptsLeft != null && code.isEmpty(),
                    supportingText = status.attemptsLeft?.let { { Text("Zły kod. Pozostało prób: $it") } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ready) onCode(code) }),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).focusRequester(focus).semantics { contentDescription = "Kod parowania" },
                )
            }
        },
    )
}

/** Korektor i wizualizacje telewizora, obsługiwane z telefonu. */
@Composable
internal fun rememberTvSoundControls(remote: RemoteClient, tv: TvState, waveform: WaveformSource): SoundControls {
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showEffects by rememberSaveable { mutableStateOf(false) }
    if (showEqualizer) {
        val station = remember { tv.station }
        EqualizerDialog(
            saved = remember { tv.equalizer },
            stationName = station?.name,
            isTv = false, // suwaki są wygodne, bo to telefon
            onChange = { remote.send(RemoteMessage.SetEqualizer(station?.id, it)) },
            onDismiss = { showEqualizer = false },
        )
    }
    if (showEffects) EffectsDialog(tv, remote, onDismiss = { showEffects = false })
    return SoundControls(
        waveform = waveform,
        visual = tv.visual,
        still = tv.still,
        onVisual = { remote.send(RemoteMessage.Visual(it)) },
        onFullscreenVisual = {
            if (tv.screen != TvScreen.Visualizer) remote.send(RemoteMessage.Screen(TvScreen.Visualizer))
            showEffects = true
        },
        onEqualizer = { showEqualizer = true },
        isLocal = false,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectsDialog(tv: TvState, remote: RemoteClient, onDismiss: () -> Unit) {
    val isShown = tv.screen == TvScreen.Visualizer
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Gotowe") } },
        dismissButton = {
            if (isShown) TextButton(onClick = { remote.send(RemoteMessage.Screen(TvScreen.Main)) }) { Text("Wyłącz") }
        },
        title = { Text("Wizualizacja na telewizorze") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VisualEffect.entries.forEach { effect ->
                    FilterChip(
                        selected = isShown && effect == tv.effect,
                        onClick = { remote.send(RemoteMessage.Effect(effect)) },
                        label = { Text(effect.label) },
                    )
                }
            }
        },
    )
}

/** Ustawienia po stronie telewizora. */
@Composable
internal fun RemoteHostSettings(host: RemoteServer) {
    val enabled by host.enabled.collectAsStateWithLifecycle(true)
    val address by host.address.collectAsStateWithLifecycle()
    val phones by host.phoneCount.collectAsStateWithLifecycle(0)
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().toggleable(value = enabled, role = Role.Switch, onValueChange = host::setEnabled).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Sterowanie z telefonu")
            Text(
                if (enabled && address != null) {
                    "W telefonie dotknij ikony telewizora w Power Radio. Adres: $address"
                } else {
                    "Power Radio w telefonie w tej samej sieci może sterować tym urządzeniem, po wpisaniu kodu."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = enabled, onCheckedChange = null)
    }
    if (phones > 0) TextButton(onClick = host::forgetPhones) { Text("Zapomnij sparowane telefony ($phones)") }
}

private const val CODE_LENGTH = 6
