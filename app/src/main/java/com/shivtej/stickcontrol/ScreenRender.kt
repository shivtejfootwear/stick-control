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

    /** Clear the kept canvas (e.g. on disconnect). */
    fun reset() { persistent?.recycle(); persistent = null; pw = 0; ph = 0 }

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

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }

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
                    }
                    // DRAWIMAGE: device icons/logos are image files; skipped for now
                }
            } catch (e: Exception) {}
            p += size
        }
        c.restore()
        return safeCopy(bmp)
    }

    private fun safeCopy(b: Bitmap): Bitmap? = try { b.copy(Bitmap.Config.ARGB_8888, false) } catch (e: Exception) { null }
}
