package dev.kidstv.shelf.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.kidstv.shelf.AppContainer
import dev.kidstv.shelf.server.NetworkInfo
import dev.kidstv.shelf.ui.components.QrCode
import dev.kidstv.shelf.ui.theme.ShelfColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Shows the QR code and address that open the list editor on a phone. */
@Composable
fun PairingScreen(container: AppContainer, firstRun: Boolean, onDone: () -> Unit) {
    if (!firstRun) BackHandler(onBack = onDone)

    val secrets by container.pairing.secrets.collectAsStateWithLifecycle()
    val library by container.libraryRepository.library.collectAsStateWithLifecycle()
    val port by container.editorPort.collectAsStateWithLifecycle()
    var ip by remember { mutableStateOf<String?>(null) }

    // The network can change (Wi-Fi reconnects, new address). Check again every few seconds.
    LaunchedEffect(Unit) {
        while (true) {
            ip = withContext(Dispatchers.IO) { NetworkInfo.lanIpv4() }
            if (port == null) container.startEditorServerInBackground()
            delay(5_000)
        }
    }

    val baseUrl = if (ip != null && port != null) "http://$ip:$port" else null
    val doneFocus = remember { FocusRequester() }
    if (!firstRun) {
        LaunchedEffect(Unit) { runCatching { doneFocus.requestFocus() } }
    }

    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(340.dp)
                .background(Color.White, RoundedCornerShape(20.dp))
                .padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (baseUrl != null) {
                QrCode("$baseUrl/#k=${secrets.token}", Modifier.fillMaxSize())
            } else {
                Text("No network", color = Color.Black, style = MaterialTheme.typography.titleLarge)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = if (firstRun) "Let's add some videos" else "Edit the video list",
                style = MaterialTheme.typography.displaySmall,
                color = ShelfColors.Ink,
            )
            Step(1, "Scan the code with your phone camera.")
            Step(2, "Paste video links. Put # in front of a folder name.")
            Step(3, "The TV updates while you type.")

            if (baseUrl != null) {
                Text("No camera? Open this address on your phone:", color = ShelfColors.Muted)
                Text(baseUrl, style = MaterialTheme.typography.headlineMedium, color = ShelfColors.Accent)
                Text(
                    text = "Then type this code:  ${secrets.code.chunked(3).joinToString(" ")}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ShelfColors.Ink,
                )
            } else {
                Text(
                    "This TV is not on a network. Connect it to Wi-Fi or a cable.",
                    color = ShelfColors.Warn,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text("Your phone must be on the same Wi-Fi as the TV.", color = ShelfColors.Muted)

            if (firstRun) {
                Text("Waiting for your list…", color = ShelfColors.Accent, style = MaterialTheme.typography.titleMedium)
            } else {
                Text("On the TV now: ${library.summary()}", color = ShelfColors.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = onDone, modifier = Modifier.focusRequester(doneFocus)) { Text("Done") }
                    OutlinedButton(onClick = { container.pairing.regenerate() }) { Text("New code (unpair phones)") }
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(34.dp).background(ShelfColors.SurfaceHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", color = ShelfColors.Accent, fontWeight = FontWeight.Bold)
        }
        Text(text, style = MaterialTheme.typography.titleMedium, color = ShelfColors.Ink)
    }
}
