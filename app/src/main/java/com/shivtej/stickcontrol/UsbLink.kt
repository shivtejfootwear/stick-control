package com.shivtej.stickcontrol

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.ProbeTable
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

/**
 * Talks to the Bruce device over a USB-C cable (serial, 115200, newline commands).
 * Independent of Wi-Fi, so Wi-Fi testing on the device does not break the control link.
 * Screen is fetched with the "display dump" serial command (hex of the draw-log).
 */
class UsbLink(private val appCtx: Context) {
    private var port: UsbSerialPort? = null
    private val ACTION = "com.shivtej.stickcontrol.USB_PERMISSION"

    @Synchronized
    fun isOpen(): Boolean = port != null

    /** Custom prober adds Espressif native-USB (VID 0x303A) as CDC ACM. */
    private fun prober(): UsbSerialProber {
        val table: ProbeTable = UsbSerialProber.getDefaultProbeTable()
        table.addProduct(0x303A, 0x1001, CdcAcmSerialDriver::class.java) // ESP32-S3 native USB
        table.addProduct(0x303A, 0x4001, CdcAcmSerialDriver::class.java)
        table.addProduct(0x303A, 0x0002, CdcAcmSerialDriver::class.java)
        return UsbSerialProber(table)
    }

    /**
     * Open the first available Bruce serial device. Requests USB permission if needed.
     * Returns a short status: "ok", "no_device", "no_permission", or an error string.
     */
    @Synchronized
    fun open(): String {
        try {
            val manager = appCtx.getSystemService(Context.USB_SERVICE) as UsbManager
            var drivers = prober().findAllDrivers(manager)
            if (drivers.isEmpty()) drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager)
            if (drivers.isEmpty()) return "no_device"
            val driver = drivers[0]
            val device = driver.device
            if (!manager.hasPermission(device)) {
                requestPermission(manager, device)
                return "no_permission"
            }
            val connection = manager.openDevice(device) ?: return "open_failed"
            val p = driver.ports[0]
            p.open(connection)
            p.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            try { p.setDTR(true); p.setRTS(true) } catch (_: Exception) {}
            port = p
            return "ok"
        } catch (e: Exception) {
            return e.message ?: "error"
        }
    }

    private fun requestPermission(manager: UsbManager, device: android.hardware.usb.UsbDevice) {
        try {
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
                PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(appCtx, 0, Intent(ACTION), flags)
            val filter = IntentFilter(ACTION)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) { try { appCtx.unregisterReceiver(this) } catch (_: Exception) {} }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
            manager.requestPermission(device, pi)
        } catch (_: Exception) {}
    }

    @Synchronized
    fun close() {
        try { port?.close() } catch (_: Exception) {}
        port = null
    }

    /** Send one command line and return the text response (best effort). */
    @Synchronized
    fun command(cmd: String): String? {
        val p = port ?: return null
        return try {
            p.write((cmd + "\n").toByteArray(), 1000)
            readFor(300)
        } catch (e: Exception) {
            null
        }
    }

    /** Fetch the device screen draw-log via "display dump" and return raw bytes. */
    @Synchronized
    fun getScreen(): ByteArray? {
        val p = port ?: return null
        return try {
            // drain any pending bytes
            readFor(40)
            p.write("display dump\n".toByteArray(), 1000)
            val text = readUntil("[End of Dump]", 1500)
            parseHexDump(text)
        } catch (e: Exception) {
            null
        }
    }

    private fun readFor(ms: Int): String {
        val p = port ?: return ""
        val buf = ByteArray(4096)
        val sb = StringBuilder()
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            val n = try { p.read(buf, 120) } catch (e: Exception) { break }
            if (n > 0) sb.append(String(buf, 0, n, Charsets.ISO_8859_1))
        }
        return sb.toString()
    }

    private fun readUntil(marker: String, ms: Int): String {
        val p = port ?: return ""
        val buf = ByteArray(4096)
        val sb = StringBuilder()
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            val n = try { p.read(buf, 150) } catch (e: Exception) { break }
            if (n > 0) {
                sb.append(String(buf, 0, n, Charsets.ISO_8859_1))
                if (sb.contains(marker)) break
            }
        }
        return sb.toString()
    }

    private fun parseHexDump(text: String): ByteArray? {
        val start = text.indexOf("Binary Dump:")
        if (start < 0) return null
        val endIdx = text.indexOf("[End of Dump]", start)
        val body = if (endIdx > 0) text.substring(start + 12, endIdx) else text.substring(start + 12)
        val out = ArrayList<Byte>(body.length / 3)
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (isHex(c) && i + 1 < body.length && isHex(body[i + 1])) {
                val hi = Character.digit(c, 16)
                val lo = Character.digit(body[i + 1], 16)
                out.add(((hi shl 4) or lo).toByte())
                i += 2
            } else i++
        }
        return if (out.isEmpty()) null else out.toByteArray()
    }

    private fun isHex(c: Char) = (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')
}
