package com.shivtej.stickcontrol

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/**
 * Renders the Bruce device screen natively from the /getscreen draw-log.
 * The log is a stream of packets: [0xAA][size][fn][uint16 args big-endian...][optional text].
 * NOT a screen cast — we redraw each command on an Android canvas.
 *
 * The device sends only a DIFF (recent unique draws), so we keep a PERSISTENT canvas
 * and apply each poll's commands on top, clearing only when FILLSCREEN arrives.
 * This reconstructs the full device screen (status bar, titles, all list items).
 */
object ScreenRender {
    private const val HEADER = 0xAA
    private const val FILLSCREEN = 0
    private const val DRAWRECT = 1
    private const val FILLRECT = 2
    private const val DRAWROUNDRECT = 3
    private const val FILLROUNDRECT = 4
    private const val DRAWCIRCLE = 5
    private const val FILLCIRCLE = 6
    private const val DRAWTRIAGLE = 7
    private const val FILLTRIANGLE = 8
    private const val DRAWELIPSE = 9
    private const val FILLELIPSE = 10
    private const val DRAWLINE = 11
    private const val DRAWARC = 12
    private const val DRAWWIDELINE = 13
    private const val DRAWCENTRESTRING = 14
    private const val DRAWRIGHTSTRING = 15
    private const val DRAWSTRING = 16
    private const val PRINT = 17
    private const val DRAWIMAGE = 18
    private const val DRAWPIXEL = 19
    private const val DRAWFASTVLINE = 20
    private const val DRAWFASTHLINE = 21
    private const val SCREEN_INFO = 99

    private const val CH = 8  // base char cell height at textsize 1
    private const val S = 4   // render scale: crisp (240x135 -> 960x540)

    private var persistent: Bitmap? = null
    private var pw = 0
    private var ph = 0
    private var lastKey: String? = null

    /** Clear the kept canvas (e.g. on disconnect). */
    fun reset() { persistent?.recycle(); persistent = null; pw = 0; ph = 0; lastKey = null }

    private fun u16(b: ByteArray, i: Int): Int {
        val v = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
        return if (v > 32767) v - 65536 else v
    }

    private fun rgb(c: Int): Int {
        val r = ((c shr 11) and 0x1F) * 255 / 31
        val g = ((c shr 5) and 0x3F) * 255 / 63
        val b = (c and 0x1F) * 255 / 31
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Apply the log onto the persistent canvas and return a fresh copy to display. */
    @Synchronized
    fun render(data: ByteArray): Bitmap? {
        if (data.size < 8) return persistent?.let { safeCopy(it) }
        var w = 240; var h = 135
        if ((data[0].toInt() and 0xFF) == HEADER && (data[2].toInt() and 0xFF) == SCREEN_INFO) {
            w = u16(data, 3); h = u16(data, 5)
        }
        if (w <= 0 || h <= 0 || w > 2000 || h > 2000) { w = 240; h = 135 }

        if (persistent == null || pw != w || ph != h) {
            persistent?.recycle()
            persistent = Bitmap.createBitmap(w * S, h * S, Bitmap.Config.ARGB_8888)
            pw = w; ph = h
            Canvas(persistent!!).drawColor(rgb(0))
        }
        val bmp = persistent!!
        val c = Canvas(bmp)
        c.save()
        c.scale(S.toFloat(), S.toFloat())

        // Fresh each frame from the device's current draw-log — no ghosting/overlap.
        c.drawColor(rgb(0))

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }

        // for drawing our own icon above the menu label
        var labelText: String? = null
        var labelTs = 0
        var labelCx = -1f; var labelTopY = -1f

        var p = 0
        while (p + 2 < data.size) {
            if ((data[p].toInt() and 0xFF) != HEADER) break
            val size = data[p + 1].toInt() and 0xFF
            if (size < 3 || p + size > data.size) break
            val fn = data[p + 2].toInt() and 0xFF
            val a = p + 3
            try {
                when (fn) {
                    FILLSCREEN -> c.drawColor(rgb(u16(data, a)))
                    FILLRECT -> { fill.color = rgb(u16(data, a + 8)); val x = u16(data, a); val y = u16(data, a + 2); c.drawRect(x.toFloat(), y.toFloat(), (x + u16(data, a + 4)).toFloat(), (y + u16(data, a + 6)).toFloat(), fill) }
                    DRAWRECT -> { stroke.color = rgb(u16(data, a + 8)); val x = u16(data, a); val y = u16(data, a + 2); c.drawRect(x.toFloat(), y.toFloat(), (x + u16(data, a + 4)).toFloat(), (y + u16(data, a + 6)).toFloat(), stroke) }
                    FILLROUNDRECT -> { fill.color = rgb(u16(data, a + 10)); val x = u16(data, a); val y = u16(data, a + 2); val rr = u16(data, a + 8).toFloat(); c.drawRoundRect(x.toFloat(), y.toFloat(), (x + u16(data, a + 4)).toFloat(), (y + u16(data, a + 6)).toFloat(), rr, rr, fill) }
                    DRAWROUNDRECT -> { stroke.color = rgb(u16(data, a + 10)); val x = u16(data, a); val y = u16(data, a + 2); val rr = u16(data, a + 8).toFloat(); c.drawRoundRect(x.toFloat(), y.toFloat(), (x + u16(data, a + 4)).toFloat(), (y + u16(data, a + 6)).toFloat(), rr, rr, stroke) }
                    FILLCIRCLE -> { fill.color = rgb(u16(data, a + 6)); c.drawCircle(u16(data, a).toFloat(), u16(data, a + 2).toFloat(), u16(data, a + 4).toFloat(), fill) }
                    DRAWCIRCLE -> { stroke.color = rgb(u16(data, a + 6)); c.drawCircle(u16(data, a).toFloat(), u16(data, a + 2).toFloat(), u16(data, a + 4).toFloat(), stroke) }
                    DRAWPIXEL -> { fill.color = rgb(u16(data, a + 4)); c.drawPoint(u16(data, a).toFloat(), u16(data, a + 2).toFloat(), fill) }
                    DRAWLINE -> { stroke.color = rgb(u16(data, a + 8)); c.drawLine(u16(data, a).toFloat(), u16(data, a + 2).toFloat(), u16(data, a + 4).toFloat(), u16(data, a + 6).toFloat(), stroke) }
                    DRAWARC -> {
                        // x,y,r,ir,startAngle,endAngle,fg,bg  (TFT angle 0 = 6 o'clock, clockwise)
                        val x = u16(data, a); val y = u16(data, a + 2); val rr = u16(data, a + 4); val ir = u16(data, a + 6)
                        val sa = u16(data, a + 8); val ea = u16(data, a + 10)
                        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE; color = rgb(u16(data, a + 12))
                            strokeWidth = (rr - ir).coerceAtLeast(1).toFloat(); strokeCap = Paint.Cap.BUTT
                        }
                        val mid = ((rr + ir) / 2f)
                        val startA = 90f + sa
                        val sweep = (ea - sa).toFloat()
                        c.drawArc(x - mid, y - mid, x + mid, y + mid, startA, sweep, false, arcPaint)
                    }
                    DRAWWIDELINE -> {
                        // ax,ay,bx,by,wd,fg,bg
                        val ax = u16(data, a); val ay = u16(data, a + 2); val bx = u16(data, a + 4); val by = u16(data, a + 6); val wd = u16(data, a + 8)
                        val wl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE; color = rgb(u16(data, a + 10))
                            strokeWidth = wd.coerceAtLeast(1).toFloat(); strokeCap = Paint.Cap.ROUND
                        }
                        c.drawLine(ax.toFloat(), ay.toFloat(), bx.toFloat(), by.toFloat(), wl)
                    }
                    DRAWFASTVLINE -> { stroke.color = rgb(u16(data, a + 6)); val x = u16(data, a); val y = u16(data, a + 2); c.drawLine(x.toFloat(), y.toFloat(), x.toFloat(), (y + u16(data, a + 4)).toFloat(), stroke) }
                    DRAWFASTHLINE -> { stroke.color = rgb(u16(data, a + 6)); val x = u16(data, a); val y = u16(data, a + 2); c.drawLine(x.toFloat(), y.toFloat(), (x + u16(data, a + 4)).toFloat(), y.toFloat(), stroke) }
                    FILLTRIANGLE, DRAWTRIAGLE -> {
                        val pnt = if (fn == FILLTRIANGLE) fill else stroke
                        pnt.color = rgb(u16(data, a + 12))
                        val path = android.graphics.Path()
                        path.moveTo(u16(data, a).toFloat(), u16(data, a + 2).toFloat())
                        path.lineTo(u16(data, a + 4).toFloat(), u16(data, a + 6).toFloat())
                        path.lineTo(u16(data, a + 8).toFloat(), u16(data, a + 10).toFloat())
                        path.close(); c.drawPath(path, pnt)
                    }
                    FILLELIPSE, DRAWELIPSE -> {
                        val pnt = if (fn == FILLELIPSE) fill else stroke
                        pnt.color = rgb(u16(data, a + 8))
                        val x = u16(data, a); val y = u16(data, a + 2); val rx = u16(data, a + 4); val ry = u16(data, a + 6)
                        c.drawOval((x - rx).toFloat(), (y - ry).toFloat(), (x + rx).toFloat(), (y + ry).toFloat(), pnt)
                    }
                    DRAWSTRING, DRAWCENTRESTRING, DRAWRIGHTSTRING, PRINT -> {
                        val x = u16(data, a); val y = u16(data, a + 2)
                        val ts = u16(data, a + 4).coerceIn(1, 8)
                        text.color = rgb(u16(data, a + 6))
                        val s = String(data, a + 10, (p + size) - (a + 10), Charsets.ISO_8859_1)
                        text.textSize = (CH * ts).toFloat()
                        text.textAlign = when (fn) {
                            DRAWCENTRESTRING -> Paint.Align.CENTER
                            DRAWRIGHTSTRING -> Paint.Align.RIGHT
                            else -> Paint.Align.LEFT
                        }
                        c.drawText(s, x.toFloat(), (y + CH * ts * 0.82f), text)
                        if (fn == DRAWCENTRESTRING && ts >= labelTs) {
                            val t = s.trim()
                            if (t.length in 1..16) { labelTs = ts; labelText = t; labelCx = x.toFloat(); labelTopY = y.toFloat() }
                        }
                    }
                }
            } catch (e: Exception) {}
            p += size
        }
        c.restore()
        return safeCopy(bmp)
    }

    /** Quick scan for the primary (largest centered) label + whether a full fillscreen occurred. */
    private fun prescan(data: ByteArray): Pair<String?, Boolean> {
        var key: String? = null
        var keyTs = 0
        var fill = false
        var p = 0
        while (p + 2 < data.size) {
            if ((data[p].toInt() and 0xFF) != HEADER) break
            val size = data[p + 1].toInt() and 0xFF
            if (size < 3 || p + size > data.size) break
            val fn = data[p + 2].toInt() and 0xFF
            val a = p + 3
            try {
                if (fn == FILLSCREEN) fill = true
                if (fn == DRAWCENTRESTRING) {
                    val ts = u16(data, a + 4).coerceIn(1, 8)
                    if (ts >= keyTs) {
                        val s = String(data, a + 10, (p + size) - (a + 10), Charsets.ISO_8859_1).trim()
                        if (s.isNotEmpty()) { keyTs = ts; key = s }
                    }
                }
            } catch (e: Exception) {}
            p += size
        }
        return Pair(key, fill)
    }

    private fun iconFor(label: String?): String {
        val s = (label ?: "").lowercase()
        return when {
            s.contains("wifi") -> "wifi"
            s == "ir" || s.contains("infra") -> "ir"
            s.contains("blue") || s == "ble" -> "ble"
            s.contains("rfid") -> "card"
            s.contains("rf") -> "ant"
            s.contains("nrf") || s.contains("lora") -> "ant"
            s.contains("fm") -> "radio"
            s.contains("gps") -> "pin"
            s.contains("clock") -> "clock"
            s.contains("file") -> "folder"
            s.contains("script") -> "code"
            s.contains("config") || s.contains("setting") -> "gear"
            s.contains("other") -> "target"
            else -> "generic"
        }
    }

    private fun drawGlyph(c: Canvas, name: String, cx: Float, cy: Float, r: Float) {
        val col = 0xFF36E0FF.toInt()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = col; strokeWidth = r * 0.16f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = col }
        when (name) {
            "wifi" -> {
                for (k in 1..3) {
                    val rr = r * (0.35f + 0.25f * k)
                    c.drawArc(cx - rr, cy - rr + r * 0.3f, cx + rr, cy + rr + r * 0.3f, 215f, 110f, false, pen)
                }
                c.drawCircle(cx, cy + r * 0.55f, r * 0.1f, dot)
            }
            "ble" -> {
                val path = android.graphics.Path()
                path.moveTo(cx - r * 0.4f, cy - r * 0.5f)
                path.lineTo(cx + r * 0.4f, cy + r * 0.5f)
                path.lineTo(cx, cy + r * 0.85f); path.lineTo(cx, cy - r * 0.85f)
                path.lineTo(cx + r * 0.4f, cy - r * 0.5f); path.lineTo(cx - r * 0.4f, cy + r * 0.5f)
                c.drawPath(path, pen)
            }
            "card" -> {
                c.drawRoundRect(cx - r * 0.8f, cy - r * 0.55f, cx + r * 0.8f, cy + r * 0.55f, r * 0.15f, r * 0.15f, pen)
                c.drawLine(cx - r * 0.8f, cy - r * 0.15f, cx + r * 0.8f, cy - r * 0.15f, pen)
            }
            "ant" -> {
                c.drawLine(cx, cy + r * 0.8f, cx, cy - r * 0.2f, pen)
                c.drawArc(cx - r * 0.5f, cy - r * 0.9f, cx + r * 0.5f, cy + r * 0.1f, 300f, 60f, false, pen)
                c.drawArc(cx - r * 0.8f, cy - r * 1.1f, cx + r * 0.8f, cy + r * 0.3f, 300f, 60f, false, pen)
                c.drawCircle(cx, cy - r * 0.2f, r * 0.12f, dot)
            }
            "radio" -> {
                c.drawRoundRect(cx - r * 0.85f, cy - r * 0.3f, cx + r * 0.85f, cy + r * 0.6f, r * 0.12f, r * 0.12f, pen)
                c.drawLine(cx - r * 0.5f, cy - r * 0.3f, cx + r * 0.3f, cy - r * 0.8f, pen)
                c.drawCircle(cx + r * 0.4f, cy + r * 0.15f, r * 0.22f, pen)
            }
            "pin" -> {
                c.drawArc(cx - r * 0.55f, cy - r * 0.7f, cx + r * 0.55f, cy + r * 0.4f, 0f, 360f, false, pen)
                val path = android.graphics.Path()
                path.moveTo(cx - r * 0.38f, cy + r * 0.05f); path.lineTo(cx, cy + r * 0.8f); path.lineTo(cx + r * 0.38f, cy + r * 0.05f)
                c.drawPath(path, pen)
                c.drawCircle(cx, cy - r * 0.15f, r * 0.15f, dot)
            }
            "clock" -> {
                c.drawCircle(cx, cy, r * 0.8f, pen)
                c.drawLine(cx, cy, cx, cy - r * 0.45f, pen)
                c.drawLine(cx, cy, cx + r * 0.3f, cy, pen)
            }
            "folder" -> {
                val path = android.graphics.Path()
                path.moveTo(cx - r * 0.8f, cy - r * 0.45f); path.lineTo(cx - r * 0.2f, cy - r * 0.45f)
                path.lineTo(cx, cy - r * 0.2f); path.lineTo(cx + r * 0.8f, cy - r * 0.2f)
                path.lineTo(cx + r * 0.8f, cy + r * 0.55f); path.lineTo(cx - r * 0.8f, cy + r * 0.55f); path.close()
                c.drawPath(path, pen)
            }
            "code" -> {
                c.drawLine(cx - r * 0.3f, cy - r * 0.6f, cx - r * 0.7f, cy, pen)
                c.drawLine(cx - r * 0.7f, cy, cx - r * 0.3f, cy + r * 0.6f, pen)
                c.drawLine(cx + r * 0.3f, cy - r * 0.6f, cx + r * 0.7f, cy, pen)
                c.drawLine(cx + r * 0.7f, cy, cx + r * 0.3f, cy + r * 0.6f, pen)
            }
            "gear" -> {
                c.drawCircle(cx, cy, r * 0.35f, pen)
                for (k in 0 until 8) {
                    val ang = Math.toRadians((k * 45).toDouble())
                    val sx = cx + (r * 0.55f * Math.cos(ang)).toFloat(); val sy = cy + (r * 0.55f * Math.sin(ang)).toFloat()
                    val ex = cx + (r * 0.8f * Math.cos(ang)).toFloat(); val ey = cy + (r * 0.8f * Math.sin(ang)).toFloat()
                    c.drawLine(sx, sy, ex, ey, pen)
                }
            }
            "target" -> {
                c.drawCircle(cx, cy, r * 0.75f, pen)
                c.drawCircle(cx, cy, r * 0.4f, pen)
                c.drawCircle(cx, cy, r * 0.1f, dot)
                c.drawLine(cx, cy - r * 0.95f, cx, cy - r * 0.75f, pen)
                c.drawLine(cx, cy + r * 0.75f, cx, cy + r * 0.95f, pen)
                c.drawLine(cx - r * 0.95f, cy, cx - r * 0.75f, cy, pen)
                c.drawLine(cx + r * 0.75f, cy, cx + r * 0.95f, cy, pen)
            }
            "ir" -> {
                c.drawRoundRect(cx - r * 0.45f, cy - r * 0.85f, cx + r * 0.45f, cy + r * 0.85f, r * 0.2f, r * 0.2f, pen)
                c.drawCircle(cx, cy - r * 0.5f, r * 0.08f, dot)
                c.drawCircle(cx - r * 0.18f, cy, r * 0.07f, dot)
                c.drawCircle(cx + r * 0.18f, cy, r * 0.07f, dot)
                c.drawCircle(cx - r * 0.18f, cy + r * 0.35f, r * 0.07f, dot)
                c.drawCircle(cx + r * 0.18f, cy + r * 0.35f, r * 0.07f, dot)
            }
            else -> { // generic
                c.drawRoundRect(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, r * 0.18f, r * 0.18f, pen)
                c.drawCircle(cx, cy, r * 0.18f, dot)
            }
        }
    }

    private fun safeCopy(b: Bitmap): Bitmap? = try { b.copy(Bitmap.Config.ARGB_8888, false) } catch (e: Exception) { null }
}
