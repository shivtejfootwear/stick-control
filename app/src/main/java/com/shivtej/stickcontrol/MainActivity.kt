package com.shivtej.stickcontrol

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

enum class Screen { HOME, SEARCH, FILES, IR, FIRMWARE, CONSOLE }

private val Blue = Color(0xFF1F5FD0)
private val BgLight = Color(0xFFF6F8FA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = AppState()
        lifecycleScope.launch {
            app.load(this@MainActivity)
            if (app.baseUrl.isNotBlank()) app.connect()  // auto-connect on open
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = BgLight)) {
                AppRoot(app)
            }
        }
    }
}

@Composable
fun AppRoot(app: AppState) {
    var screen by remember { mutableStateOf(Screen.HOME) }
    var showConnect by remember { mutableStateOf(false) }

    Surface(color = BgLight) {
        Column(Modifier.fillMaxSize()) {
            TopBar(app, onSettings = { showConnect = true }, screen = screen, onBack = { screen = Screen.HOME })
            Box(Modifier.weight(1f)) {
                when (screen) {
                    Screen.HOME -> HomeScreen(app, go = { screen = it })
                    Screen.SEARCH -> SearchScreen(app, go = { screen = it })
                    Screen.FILES -> FilesScreen(app)
                    Screen.IR -> IrRemoteScreen(app)
                    Screen.FIRMWARE -> FirmwareScreen(app)
                    Screen.CONSOLE -> ConsoleScreen(app)
                }
            }
        }
    }

    if (showConnect) {
        ConnectDialog(app, onDismiss = { showConnect = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectDialog(app: AppState, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Device connection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val wifi = app.mode == ConnMode.WIFI
                    Button(
                        onClick = { app.mode = ConnMode.WIFI },
                        colors = if (wifi) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                        modifier = Modifier.weight(1f)
                    ) { Text("WiFi") }
                    Button(
                        onClick = { app.mode = ConnMode.USB },
                        colors = if (!wifi) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                        modifier = Modifier.weight(1f)
                    ) { Text("USB Cable") }
                }
                if (app.mode == ConnMode.WIFI) {
                    OutlinedTextField(app.baseUrl, { app.baseUrl = it }, label = { Text("Device address") }, singleLine = true)
                    OutlinedTextField(app.user, { app.user = it }, label = { Text("WebUI user") }, singleLine = true)
                    OutlinedTextField(app.pass, { app.pass = it }, label = { Text("WebUI password") }, singleLine = true)
                } else {
                    Text("Connect the device with a USB-C OTG cable, then press Connect. Allow the USB permission popup. WiFi testing works safely in this mode.", style = MaterialTheme.typography.bodySmall)
                }
                Text(app.status, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    app.save(ctx)
                    app.connect()
                    if (app.connected) onDismiss()
                }
            }) { Text(if (app.connecting) "Connecting..." else "Connect") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
