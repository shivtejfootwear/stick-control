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

/** Simple shared state for the whole app. */
class AppState {
    val client = BruceClient()

    var connected by mutableStateOf(false)
    var connecting by mutableStateOf(false)
    var status by mutableStateOf("Not connected")
    var battery by mutableStateOf("")

    var baseUrl by mutableStateOf("http://172.0.0.1")
    var user by mutableStateOf("admin")
    var pass by mutableStateOf("bruce")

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
        client.baseUrl = baseUrl
        client.user = user
        client.pass = pass
    }

    suspend fun connect() {
        connecting = true
        status = "Connecting..."
        applyToClient()
        val ok = withContext(Dispatchers.IO) { client.ping() }
        connected = ok
        status = if (ok) "Connected" else "Device not found"
        connecting = false
    }

    // ---- helpers used by the UI ----

    fun toast(msg: String) {
        appCtx?.let { Toast.makeText(it, msg, Toast.LENGTH_SHORT).show() }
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
            val r = withContext(Dispatchers.IO) { client.irSendFromFile(path) }
            toast(if (r.ok) "Signal sent" else "Could not send: ${r.body}")
        }
    }

    fun navKey(dir: String) {
        if (!need()) return
        scope.launch {
            withContext(Dispatchers.IO) { client.command("say nav $dir") }
        }
    }

    fun quickCommand(label: String) {
        if (!need()) return
        toast("$label opens on the device screen")
    }
}
