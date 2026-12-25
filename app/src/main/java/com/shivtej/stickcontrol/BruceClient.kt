package com.shivtej.stickcontrol

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import javax.net.SocketFactory
import java.util.concurrent.TimeUnit

/**
 * Talks to a device running Bruce firmware over its WebUI (Wi-Fi).
 * Base URL example: http://192.168.1.50  or  http://172.0.0.1 (AP mode) or http://bruce.local
 * Default WebUI login: admin / bruce
 *
 * All calls are blocking; always call them off the main thread.
 */
class BruceClient(
    var baseUrl: String = "http://172.0.0.1",
    var user: String = "admin",
    var pass: String = "bruce"
) {
    private var http = buildClient(null, null)

    private fun buildClient(sf: SocketFactory?, dns: Dns?): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
        if (sf != null) b.socketFactory(sf)
        if (dns != null) b.dns(dns)
        return b.build()
    }

    /**
     * Bind all requests to a specific network (the device's Wi-Fi AP), so they
     * work even when that Wi-Fi has no internet and Android keeps mobile data as default.
     */
    fun useNetwork(sf: SocketFactory?, resolver: ((String) -> List<InetAddress>)?) {
        val dns = if (resolver != null) object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                try { resolver(hostname) } catch (e: Exception) { Dns.SYSTEM.lookup(hostname) }
        } else null
        http = buildClient(sf, dns)
    }

    private fun auth() = Credentials.basic(user, pass)

    private fun root() = baseUrl.trimEnd('/')

    data class Result(val ok: Boolean, val body: String)

    /** Run any Bruce serial command through the /cm endpoint. */
    fun command(cmd: String): Result {
        return try {
            val form = FormBody.Builder().add("cmnd", cmd).build()
            val req = Request.Builder()
                .url("${root()}/cm")
                .header("Authorization", auth())
                .post(form)
                .build()
            http.newCall(req).execute().use { r ->
                Result(r.isSuccessful, r.body?.string() ?: "")
            }
        } catch (e: Exception) {
            Result(false, e.message ?: "error")
        }
    }

    private fun get(path: String): Result {
        return try {
            val req = Request.Builder()
                .url("${root()}$path")
                .header("Authorization", auth())
                .get()
                .build()
            http.newCall(req).execute().use { r ->
                Result(r.isSuccessful, r.body?.string() ?: "")
            }
        } catch (e: Exception) {
            Result(false, e.message ?: "error")
        }
    }

    /** True when the device WebUI answers at all (any HTTP status = reachable). */
    fun ping(): Boolean {
        return try {
            val req = Request.Builder()
                .url("${root()}/")
                .header("Authorization", auth())
                .get()
                .build()
            http.newCall(req).execute().use { true }
        } catch (e: Exception) {
            // fall back to the command endpoint before giving up
            try {
                val form = FormBody.Builder().add("cmnd", "echo ping").build()
                val req = Request.Builder().url("${root()}/cm").header("Authorization", auth()).post(form).build()
                http.newCall(req).execute().use { true }
            } catch (e2: Exception) {
                false
            }
        }
    }

    fun systemInfo(): Result = get("/systeminfo")

    /** List files/folders. Bruce returns JSON from /listfiles. */
    fun listFiles(path: String = "/"): Result = get("/listfiles?folder=$path")

    /** Download a file's raw bytes from the device. */
    fun downloadFile(path: String): ByteArray? {
        return try {
            val req = Request.Builder()
                .url("${root()}/file?path=$path")
                .header("Authorization", auth())
                .get()
                .build()
            http.newCall(req).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Grab the current device screen as a bitmap (best effort). */
    fun screenshot(): Bitmap? {
        for (ep in listOf("/screen", "/screenshot", "/screen.bmp")) {
            try {
                val req = Request.Builder()
                    .url("${root()}$ep")
                    .header("Authorization", auth())
                    .get()
                    .build()
                http.newCall(req).execute().use { r ->
                    if (r.isSuccessful) {
                        val bytes = r.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (bmp != null) return bmp
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    // --- IR helpers (all run through the /cm serial bridge) ---

    fun irSendFromFile(path: String): Result = command("ir tx_from_file $path")

    fun irReceive(timeoutSec: Int = 10): Result = command("ir rx $timeoutSec")

    fun irReceiveRaw(timeoutSec: Int = 10): Result = command("ir rx raw $timeoutSec")

    /** Send a decoded IR signal: protocol, address, value. */
    fun irSend(protocol: String, address: String, value: String): Result =
        command("ir tx $protocol $address $value")
}
