package com.shivtej.stickcontrol

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import javax.net.SocketFactory
import java.util.concurrent.TimeUnit

/**
 * Talks to a device running Bruce firmware over its WebUI (Wi-Fi).
 * Bruce WebUI uses COOKIE login (POST /login), not HTTP Basic auth.
 * Default login: admin / bruce. Base URL e.g. http://172.0.0.1
 * All calls are blocking; call them off the main thread.
 */
class BruceClient(
    var baseUrl: String = "http://172.0.0.1",
    var user: String = "admin",
    var pass: String = "bruce"
) {
    data class Result(val ok: Boolean, val body: String)

    private val jar = SimpleCookieJar()
    private var http = buildClient(null, null)

    private fun buildClient(sf: SocketFactory?, dns: Dns?): OkHttpClient {
        val b = OkHttpClient.Builder()
            .cookieJar(jar)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
        if (sf != null) b.socketFactory(sf)
        if (dns != null) b.dns(dns)
        return b.build()
    }

    /** Bind requests to the device Wi-Fi (no-internet AP). */
    fun useNetwork(sf: SocketFactory?, resolver: ((String) -> List<InetAddress>)?) {
        val dns = if (resolver != null) object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                try { resolver(hostname) } catch (e: Exception) { Dns.SYSTEM.lookup(hostname) }
        } else null
        http = buildClient(sf, dns)
    }

    private fun root() = baseUrl.trimEnd('/')

    /** Log in and obtain the BRUCESESSION cookie. Returns true if the session works. */
    fun login(): Boolean {
        return try {
            jar.clear()
            val form = FormBody.Builder().add("username", user).add("password", pass).build()
            val req = Request.Builder().url("${root()}/login").post(form).build()
            http.newCall(req).execute().use { }
            // confirm the session is valid
            systemInfo().ok
        } catch (e: Exception) {
            false
        }
    }

    /** Cookie string for a WebView (e.g. "BRUCESESSION=abc"). */
    fun sessionCookie(): String? = jar.sessionCookie()

    private fun get(path: String): Result = try {
        val req = Request.Builder().url("${root()}$path").get().build()
        http.newCall(req).execute().use { r -> Result(r.isSuccessful, r.body?.string() ?: "") }
    } catch (e: Exception) { Result(false, e.message ?: "error") }

    /** Run any Bruce serial command through /cm. */
    fun command(cmd: String): Result = try {
        val form = FormBody.Builder().add("cmnd", cmd).build()
        val req = Request.Builder().url("${root()}/cm").post(form).build()
        http.newCall(req).execute().use { r -> Result(r.isSuccessful, r.body?.string() ?: "") }
    } catch (e: Exception) { Result(false, e.message ?: "error") }

    fun ping(): Boolean = login()

    fun systemInfo(): Result = get("/systeminfo")

    fun listFiles(path: String = "/"): Result = get("/listfiles?folder=$path")

    fun downloadFile(path: String): ByteArray? = try {
        val req = Request.Builder().url("${root()}/file?path=$path").get().build()
        http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
    } catch (e: Exception) { null }

    /** Raw screen draw-log from /getscreen (binary), for native rendering. */
    fun getScreen(): ByteArray? = try {
        val req = Request.Builder().url("${root()}/getscreen").get().build()
        http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
    } catch (e: Exception) { null }

    // --- IR helpers (all via /cm) ---
    fun irSendFromFile(path: String): Result = command("ir tx_from_file $path")
    fun irReceive(timeoutSec: Int = 10): Result = command("ir rx $timeoutSec")
    fun irSend(protocol: String, address: String, value: String): Result =
        command("ir tx $protocol $address $value")

    // --- device navigation (nav up/down/sel/esc/prev/next) ---
    fun nav(dir: String): Result = command("nav $dir")
}

/** Minimal in-memory cookie jar keyed by host. */
class SimpleCookieJar : CookieJar {
    private val store = HashMap<String, MutableList<Cookie>>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        for (c in cookies) {
            list.removeAll { it.name == c.name }
            list.add(c)
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> = store[url.host]?.toList() ?: emptyList()

    @Synchronized
    fun clear() = store.clear()

    @Synchronized
    fun sessionCookie(): String? {
        for (list in store.values) {
            val c = list.firstOrNull { it.name == "BRUCESESSION" }
            if (c != null) return "${c.name}=${c.value}"
        }
        return null
    }
}
