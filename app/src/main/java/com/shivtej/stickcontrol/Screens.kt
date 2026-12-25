package com.shivtej.stickcontrol

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Blue = Color(0xFF1F5FD0)
private val Card = Color.White
private val Line = Color(0xFFDCE2E8)
private val Grey = Color(0xFF64717E)
private val Red = Color(0xFFB3261E)

// ---------- small reusable pieces ----------

@Composable
fun StatusChip(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(3.dp))
        Text(text, color = color, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(app: AppState, onSettings: () -> Unit, screen: Screen, onBack: () -> Unit) {
    Surface(color = BgLightLocal, shadowElevation = 0.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (screen != Screen.HOME) {
                Icon(Icons.Default.ArrowBack, "Back",
                    modifier = Modifier.size(22.dp).clickable { onBack() })
                Spacer(Modifier.width(8.dp))
            }
            Text(title(screen), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            val online = app.connected
            StatusChip(
                if (online) Icons.Default.Wifi else Icons.Default.WifiOff,
                if (online) "Connected" else "Offline",
                if (online) Color(0xFF0B7A4B) else Grey
            )
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Default.Settings, "Settings",
                tint = Grey, modifier = Modifier.size(20.dp).clickable { onSettings() })
        }
    }
}

private val BgLightLocal = Color(0xFFF6F8FA)

private fun title(s: Screen) = when (s) {
    Screen.HOME -> "Stick Control"
    Screen.SEARCH -> "Search"
    Screen.FILES -> "Files"
    Screen.IR -> "IR Remote"
    Screen.FIRMWARE -> "Firmware"
    Screen.CONSOLE -> "Console"
}

@Composable
fun SectionLabel(text: String) {
    Text(text, color = Grey, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 2.dp, top = 10.dp, bottom = 6.dp))
}

@Composable
fun Tile(icon: ImageVector, label: String, enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit) {
    val bg = if (selected) Blue else if (enabled) Card else Color(0xFFEDF0F3)
    val fg = if (selected) Color.White else if (enabled) Color(0xFF17212B) else Grey
    Column(
        Modifier.height(54.dp)
            .background(bg, RoundedCornerShape(9.dp))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = fg, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ListRow(icon: ImageVector, title: String, sub: String? = null, trailing: ImageVector? = null, onClick: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Blue, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            if (sub != null) Text(sub, color = Grey, fontSize = 11.5.sp)
        }
        if (trailing != null) Icon(trailing, null, tint = Grey, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Card, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

// ---------- HOME ----------

@Composable
fun HomeScreen(app: AppState, go: (Screen) -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)) {

        Surface(
            onClick = { go(Screen.SEARCH) },
            color = Card, shape = RoundedCornerShape(9.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB9C4CF))
        ) {
            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = Grey, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text("Search function, file or remote", color = Grey, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(10.dp))
        LiveScreenCard(app)

        SectionLabel("Ready to use")
        val ready = listOf(
            Icons.Default.SettingsRemote to "IR Remote",
            Icons.Default.Folder to "Files",
            Icons.Default.Wifi to "WiFi",
            Icons.Default.Bluetooth to "Bluetooth",
            Icons.Default.Schedule to "Clock",
            Icons.Default.Code to "Scripts",
            Icons.Default.SystemUpdate to "Firmware",
            Icons.Default.Terminal to "Console"
        )
        Grid(ready) { label ->
            when (label) {
                "IR Remote" -> go(Screen.IR)
                "Files" -> go(Screen.FILES)
                "Firmware" -> go(Screen.FIRMWARE)
                "Console" -> go(Screen.CONSOLE)
                else -> app.quickCommand(label)
            }
        }

        SectionLabel("Needs add-on module")
        val addon = listOf(
            Icons.Default.SettingsInputAntenna to "RF",
            Icons.Default.CreditCard to "RFID",
            Icons.Default.Radio to "FM",
            Icons.Default.LocationOn to "GPS",
            Icons.Default.SettingsInputAntenna to "NRF24",
            Icons.Default.SettingsInputAntenna to "LoRa",
            Icons.Default.Lan to "Ethernet"
        )
        GridDisabled(addon)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Grid(items: List<Pair<ImageVector, String>>, onClick: (String) -> Unit) {
    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (ic, lb) -> Box(Modifier.weight(1f)) { Tile(ic, lb) { onClick(lb) } } }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun GridDisabled(items: List<Pair<ImageVector, String>>) {
    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (ic, lb) -> Box(Modifier.weight(1f)) { Tile(ic, lb, enabled = false) {} } }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun LiveScreenCard(app: AppState) {
    var live by remember { mutableStateOf(false) }
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var note by remember { mutableStateOf("") }

    // Dim the device backlight while mirroring; restore when off.
    LaunchedEffect(live, app.connected) {
        if (app.connected) app.dimDevice(live)
    }

    LaunchedEffect(live, app.connected) {
        var fails = 0
        while (live && app.connected) {
            val b = withContext(Dispatchers.IO) {
                val data = app.deviceScreen()
                if (data != null) ScreenRender.render(data) else null
            }
            if (b != null) { bmp = b; note = ""; fails = 0 }
            else {
                fails++
                if (bmp == null) note = "Reading device screen..."
                if (fails >= 3) { app.reconnect(); fails = 0 }
            }
            delay(600)
        }
    }

    CardBox {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Smartphone, null, tint = Blue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Device screen", fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(checked = live, onCheckedChange = { live = it }, enabled = app.connected)
        }
        Box(
            Modifier.fillMaxWidth().aspectRatio(240f / 135f).padding(horizontal = 10.dp, vertical = 2.dp)
                .background(Color(0xFF05080C), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            val b = bmp
            if (b != null && live) {
                androidx.compose.foundation.Image(
                    b.asImageBitmap(), "device screen",
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit
                )
            } else {
                Text(
                    if (!app.connected) "Connect the device first"
                    else if (live) note.ifBlank { "Reading..." } else "Turn on to see the device screen",
                    color = Grey, fontSize = 12.sp
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) { Tile(Icons.Default.KeyboardArrowUp, "Up") { app.navKey("up") } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.Done, "OK", selected = true) { app.navKey("sel") } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.KeyboardArrowDown, "Down") { app.navKey("down") } }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) { Tile(Icons.Default.ChevronLeft, "Prev") { app.navKey("prev") } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.Undo, "Back") { app.navKey("esc") } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.ChevronRight, "Next") { app.navKey("next") } }
        }
        Text(
            "Up/Down: move  ·  OK: open  ·  Back: exit  ·  Prev/Next: switch menu",
            color = Grey, fontSize = 10.5.sp,
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
        )
    }
}

// ---------- SEARCH ----------

@Composable
fun SearchScreen(app: AppState, go: (Screen) -> Unit) {
    var q by remember { mutableStateOf("") }
    val all = listOf(
        Triple("AC Remote", "IR Remote", Screen.IR),
        Triple("TV Remote", "IR Remote", Screen.IR),
        Triple("Capture signal", "IR Remote", Screen.IR),
        Triple("Files", "Device storage", Screen.FILES),
        Triple("Firmware update", "Device", Screen.FIRMWARE),
        Triple("Live screen", "Home", Screen.HOME),
    )
    val shown = all.filter { q.isBlank() || it.first.contains(q, true) || it.second.contains(q, true) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(
            q, { q = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Type a function or file name") },
            leadingIcon = { Icon(Icons.Default.Search, null) }
        )
        Spacer(Modifier.height(10.dp))
        SectionLabel("Functions")
        CardBox {
            shown.forEachIndexed { i, (name, cat, dest) ->
                if (i > 0) HorizontalDivider(color = Color(0xFFEDF0F3))
                ListRow(Icons.Default.ChevronRight, name, cat) { go(dest) }
            }
        }
    }
}

// ---------- FILES ----------

@Composable
fun FilesScreen(app: AppState) {
    val scope = rememberCoroutineScope()
    var raw by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { app.client.listFiles("/") }
            raw = if (r.ok) r.body else "Could not read files: ${r.body}"
            loading = false
        }
    }
    LaunchedEffect(app.connected) { if (app.connected) refresh() }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { refresh() }, enabled = app.connected, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Refresh")
            }
            OutlinedButton(onClick = { app.toast("Open a file row to download") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Save to phone")
            }
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel(if (loading) "Loading..." else "Files on device")
        CardBox {
            val names = parseFileNames(raw)
            if (names.isEmpty()) {
                ListRow(Icons.Default.Info, if (app.connected) "No files found" else "Connect the device first")
            } else {
                names.forEachIndexed { i, n ->
                    if (i > 0) HorizontalDivider(color = Color(0xFFEDF0F3))
                    ListRow(if (n.endsWith("/")) Icons.Default.Folder else Icons.Default.InsertDriveFile, n, trailing = Icons.Default.Download) {
                        app.downloadToPhone("/$n", n)
                    }
                }
            }
        }
    }
}

private fun parseFileNames(body: String): List<String> {
    if (body.isBlank()) return emptyList()
    // Bruce /listfiles returns JSON; pull out any "name":"..." values, else split lines.
    val rx = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"")
    val names = rx.findAll(body).map { it.groupValues[1] }.toList()
    if (names.isNotEmpty()) return names
    return body.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("{") && !it.startsWith("[") }
}

// ---------- IR REMOTE ----------

@Composable
fun IrRemoteScreen(app: AppState) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("AC") }
    var temp by remember { mutableStateOf(24) }
    var lastSaved by remember { mutableStateOf("/ac_remote.ir") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) { Tile(Icons.Default.AcUnit, "AC", selected = tab == "AC") { tab = "AC" } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.Tv, "TV", selected = tab == "TV") { tab = "TV" } }
            Box(Modifier.weight(1f)) { Tile(Icons.Default.InsertDriveFile, "Saved", selected = tab == "Saved") { tab = "Saved" } }
        }
        Spacer(Modifier.height(10.dp))

        if (tab == "AC") {
            CardBox {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Icons.Default.Remove) { if (temp > 16) temp-- }
                    Text("$temp°C", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    IconBtn(Icons.Default.Add) { if (temp < 30) temp++ }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { Tile(Icons.Default.PowerSettingsNew, "On", selected = true) { app.sendIr("$lastSaved") } }
                Box(Modifier.weight(1f)) { ColoredTile(Icons.Default.PowerSettingsNew, "Off", Red) { app.sendIr("/ac_off.ir") } }
                Box(Modifier.weight(1f)) { Tile(Icons.Default.AcUnit, "Cool") { app.sendIr("/ac_cool.ir") } }
                Box(Modifier.weight(1f)) { Tile(Icons.Default.Air, "Fan") { app.sendIr("/ac_fan.ir") } }
            }
        } else if (tab == "TV") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { ColoredTile(Icons.Default.PowerSettingsNew, "Power", Red) { app.sendIr("/tv_power.ir") } }
                Box(Modifier.weight(1f)) { Tile(Icons.Default.Add, "Vol +") { app.sendIr("/tv_volup.ir") } }
                Box(Modifier.weight(1f)) { Tile(Icons.Default.Remove, "Vol -") { app.sendIr("/tv_voldn.ir") } }
                Box(Modifier.weight(1f)) { Tile(Icons.Default.VolumeOff, "Mute") { app.sendIr("/tv_mute.ir") } }
            }
        } else {
            CardBox {
                ListRow(Icons.Default.InsertDriveFile, "ac_remote.ir", "Tap to send") { app.sendIr("/ac_remote.ir") }
                HorizontalDivider(color = Color(0xFFEDF0F3))
                ListRow(Icons.Default.InsertDriveFile, "tv_hall.ir", "Tap to send") { app.sendIr("/tv_hall.ir") }
            }
        }

        SectionLabel("Signal not working?")
        CardBox {
            ListRow(Icons.Default.Search, "Check saved signal", "Reads the file and shows if it is empty") {
                scope.launch {
                    val data = withContext(Dispatchers.IO) { app.client.downloadFile(lastSaved) }
                    app.toast(if (data == null || data.isEmpty()) "Signal file is empty or missing" else "File looks OK (${data.size} bytes)")
                }
            }
            HorizontalDivider(color = Color(0xFFEDF0F3))
            ListRow(Icons.Default.SettingsRemote, "Capture again", "Point the remote, press a button") {
                scope.launch {
                    app.toast("Capturing... press the remote button now")
                    val r = withContext(Dispatchers.IO) { app.deviceCommand("ir rx 10") }
                    app.toast(if (r.ok && r.body.isNotBlank()) "Got a signal" else "No signal. Hold remote close and straight")
                }
            }
            HorizontalDivider(color = Color(0xFFEDF0F3))
            ListRow(Icons.Default.Info, "Blue Star AC tip", "Keep device 1–2 ft away, straight at AC") {}
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun IconBtn(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 40.dp, height = 36.dp).background(Color(0xFFEDF1F6), RoundedCornerShape(9.dp)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun ColoredTile(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.height(54.dp).background(Card, RoundedCornerShape(9.dp))
            .then(Modifier.clickable { onClick() }),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = color, fontSize = 11.5.sp)
    }
}

// ---------- FIRMWARE ----------

@Composable
fun FirmwareScreen(app: AppState) {
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf("") }
    LaunchedEffect(app.connected) {
        if (app.connected) {
            val r = withContext(Dispatchers.IO) { app.client.systemInfo() }
            info = if (r.ok) r.body else "Could not read device info"
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        SectionLabel("Device")
        CardBox {
            ListRow(Icons.Default.Memory, "Firmware", if (info.isBlank()) "Connect to read version" else info.take(120))
        }
        SectionLabel("Update firmware")
        CardBox {
            ListRow(Icons.Default.Download, "Download latest Bruce (.bin)", "Saves the file on your phone") {
                app.openUrl("https://github.com/BruceDevices/firmware/releases")
            }
            HorizontalDivider(color = Color(0xFFEDF0F3))
            ListRow(Icons.Default.Usb, "Flash with cable", "Connect device by USB-C, keep phone charging") {
                app.toast("Keep the cable steady and phone charged while flashing")
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Flashing over cable needs USB-OTG. Do not remove the cable midway or the device can stop working.",
            color = Grey, fontSize = 12.sp)
    }
}

// ---------- CONSOLE (send any Bruce command) ----------

@Composable
fun ConsoleScreen(app: AppState) {
    val scope = rememberCoroutineScope()
    var cmd by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun run(c: String) {
        if (c.isBlank()) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { app.deviceCommand(c) }
            out = "> $c\n" + (if (r.body.isBlank()) (if (r.ok) "(ok)" else "(failed)") else r.body.trim()) + "\n\n" + out
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(
            cmd, { cmd = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Type a command, e.g. say hello") },
            leadingIcon = { Icon(Icons.Default.Terminal, null) }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { run(cmd); cmd = "" }, enabled = app.connected && !busy, modifier = Modifier.weight(1f)) {
                Text(if (busy) "Running..." else "Send")
            }
            OutlinedButton(onClick = { out = "" }, modifier = Modifier.weight(1f)) { Text("Clear") }
        }
        SectionLabel("Quick commands")
        val quick = listOf("systeminfo", "ir rx 10", "led 255 0 0", "led 0 0 0", "reboot")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            quick.forEach { q ->
                AssistChip(onClick = { run(q) }, label = { Text(q, fontSize = 12.sp) }, enabled = app.connected)
            }
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("Output")
        Surface(color = Color(0xFF05080C), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxSize()) {
            Text(
                if (out.isBlank()) "Output will show here" else out,
                color = Color(0xFF9FE6C0), fontSize = 12.sp,
                modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState())
            )
        }
    }
}
