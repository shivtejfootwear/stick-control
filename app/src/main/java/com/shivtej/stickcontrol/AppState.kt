package com.shivtej.stickcontrol

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Context.dataStore by preferencesDataStore(name = "stick_control")

private val KEY_URL = stringPreferencesKey("base_url")
private val KEY_USER = stringPreferencesKey("user")
private val KEY_PASS = stringPreferencesKey("pass")

enum class ConnMode { WIFI, USB }

/** Simple shared state for the whole app. */
class AppState {
    val client = BruceClient()
    private var usb: UsbLink? = null

    var mode by mutableStateOf(ConnMode.WIFI)
    var connected by mutableStateOf(false)
    var connecting by mutableStateOf(false)
    var status by mutableStateOf("Not connected")
    var battery by mutableStateOf("")

    var baseUrl by mutableStateOf("http://172.0.0.1")
    var user by mutableStateOf("admin")
    var pass by mutableStateOf("bruce")

    private fun usbLink(): UsbLink? {
        val c = appCtx ?: return null
        if (usb == null) usb = UsbLink(c)
        return usb
    }

    /** Route a device command through the active transport (call on IO thread). */
    fun deviceCommand(c: String): BruceClient.Result {
        return if (mode == ConnMode.USB) {
            val r = usbLink()?.command(c)
            BruceClient.Result(r != null, r ?: "")
        } else client.command(c)
    }

    /** Route a screen fetch through the active transport (call on IO thread). */
    fun deviceScreen(): ByteArray? =
        if (mode == ConnMode.USB) usbLink()?.getScreen() else client.getScreen()

    private var appCtx: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    suspend fun load(ctx: Context) {
        appCtx = ctx.applicationContext
        val p = ctx.dataStore.data.first()
        baseUrl = p[KEY_URL] ?: baseUrl
        user = p[KEY_USER] ?: user
        pass = p[KEY_PASS] ?: pass
        applyToClient()
    }

    suspend fun save(ctx: Context) {
        ctx.dataStore.edit {
            it[KEY_URL] = baseUrl
            it[KEY_USER] = user
            it[KEY_PASS] = pass
        }
        applyToClient()
    }

    private fun applyToClient() {
        var url = baseUrl.trim()
        if (url.isNotEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://$url"
        }
        baseUrl = url
        client.baseUrl = url
        client.user = user
        client.pass = pass
    }

    /** Find the Wi-Fi network (even one without internet) and bind the client to it. */
    private fun bindToWifi() {
        val ctx = appCtx ?: return
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            var wifi: android.net.Network? = null
            for (n in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) { wifi = n; break }
            }
            if (wifi != null) {
                val net = wifi
                // Bind the whole process to the device Wi-Fi so OkHttp AND the WebView use it,
                // even when that Wi-Fi has no internet.
                try { cm.bindProcessToNetwork(net) } catch (e: Exception) {}
                client.useNetwork(net.socketFactory) { host -> net.getAllByName(host).toList() }
            } else {
                client.useNetwork(null, null)
            }
        } catch (e: Exception) {
            client.useNetwork(null, null)
        }
    }

    suspend fun connect() {
        connecting = true
        status = "Connecting..."
        if (mode == ConnMode.USB) {
            val res = withContext(Dispatchers.IO) { usbLink()?.open() ?: "no_device" }
            connected = res == "ok"
            status = when (res) {
                "ok" -> "Connected (USB)"
                "no_device" -> "No USB device. Connect the cable with an OTG adapter"
                "no_permission" -> "Allow USB access, then press Connect again"
                else -> "USB error: $res"
            }
            connecting = false
            return
        }
        applyToClient()
        bindToWifi()
        val ok = withContext(Dispatchers.IO) { client.ping() }
        connected = ok
        status = if (ok) "Connected" else "Device not found. Wi-Fi = BruceNet, mobile data off?"
        connecting = false
    }

    /** Re-bind to Wi-Fi and log in again (used to auto-recover a dropped link). */
    suspend fun reconnect(): Boolean {
        if (mode == ConnMode.USB) {
            val ok = withContext(Dispatchers.IO) { (usbLink()?.isOpen() == true) || usbLink()?.open() == "ok" }
            connected = ok
            return ok
        }
        applyToClient()
        bindToWifi()
        val ok = withContext(Dispatchers.IO) { client.login() }
        connected = ok
        if (!ok) status = "Reconnecting..."
        return ok
    }

    // ---- helpers used by the UI ----

    fun toast(msg: String) {
        appCtx?.let { Toast.makeText(it, msg, Toast.LENGTH_SHORT).show() }
    }

    /** Download a device file and save it into the phone's Downloads folder. */
    fun downloadToPhone(devicePath: String, name: String) {
        if (!need()) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val data = client.downloadFile(devicePath) ?: return@withContext false
                saveToDownloads(name, data)
            }
            toast(if (ok) "Saved $name to Downloads" else "Download failed")
        }
    }

    private fun saveToDownloads(name: String, bytes: ByteArray): Boolean {
        val ctx = appCtx ?: return false
        return try {
            val safe = name.substringAfterLast('/').ifBlank { "stick_file" }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, safe)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
                values.clear()
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                java.io.File(dir, safe).writeBytes(bytes)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    fun openUrl(url: String) {
        val ctx = appCtx ?: return
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    private fun need(): Boolean {
        if (!connected) { toast("Connect the device first"); return false }
        return true
    }

    fun sendIr(path: String) {
        if (!need()) return
        scope.launch {
            val r = withContext(Dispatchers.IO) { deviceCommand("ir tx_from_file $path") }
            toast(if (r.ok) "Signal sent" else "Could not send")
        }
    }

    fun navKey(dir: String) {
        if (!need()) return
        scope.launch {
            withContext(Dispatchers.IO) { deviceCommand("nav $dir") }
        }
    }

    fun webUrl(): String = baseUrl
    fun sessionCookie(): String? = client.sessionCookie()

    /** Open a device function by name using Bruce's loader. */
    fun quickCommand(label: String) {
        if (!need()) return
        val app = when (label) {
            "WiFi" -> "WiFi"
            "Bluetooth" -> "BLE"
            "Clock" -> "Clock"
            "Scripts" -> "Others"
            else -> label
        }
        scope.launch {
            withContext(Dispatchers.IO) { deviceCommand("loader open $app") }
            toast("Opened $label — turn on Device screen to see it")
        }
    }

    /** Dim the device backlight to near-off while mirroring (firmware min is 1%), restore after. */
    fun dimDevice(on: Boolean) {
        if (!connected) return
        scope.launch {
            withContext(Dispatchers.IO) { deviceCommand("screen brightness " + if (on) "1" else "180") }
        }
    }
}
