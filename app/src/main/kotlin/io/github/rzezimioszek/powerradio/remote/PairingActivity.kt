package io.github.rzezimioszek.powerradio.remote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.github.rzezimioszek.powerradio.core.ui.PowerRadioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Kod parowania na telewizorze. Znika sam po wpisaniu kodu w telefonie; Wstecz odrzuca prośbę. */
@AndroidEntryPoint
class PairingActivity : ComponentActivity() {

    @Inject lateinit var server: RemoteServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lifecycleScope.launch {
            server.pairing.first { it == null }
            finish()
        }
        setContent {
            val request by server.pairing.collectAsStateWithLifecycle()
            PowerRadioTheme(darkTheme = true, dynamicColor = false) {
                Surface(Modifier.fillMaxSize()) {
                    request?.let { Code(it) }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Code(request: PairingRequest) {
        Column(
            Modifier.padding(horizontal = 48.dp, vertical = 27.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Sterowanie z telefonu", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(
                "${request.phone} chce sterować radiem na tym urządzeniu. Wpisz w telefonie kod:",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(request.code.chunked(3).joinToString(" "), fontSize = 64.sp, color = MaterialTheme.colorScheme.primary)
            Text("To nie Ty? Naciśnij Wstecz, aby odrzucić.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }

    override fun onStop() {
        super.onStop()
        // Wstecz albo wyjście z aplikacji: kodu nikt już nie widzi, więc prośba przepada.
        if (!isChangingConfigurations) {
            server.declinePairing()
            finish()
        }
    }
}
