package vn.savify.karaoke

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.view.View

/** Icon ve bang code (khong phu thuoc font, khong bi o vuong tren TV). Khung 24x24. */
class IconView(ctx: Context, var kind: String, var color: Int = Color.WHITE) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        fill.style = Paint.Style.FILL
        line.style = Paint.Style.STROKE
        line.strokeWidth = 2.2f
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
    }

    fun set(k: String, c: Int = color) {
        kind = k
        color = c
        invalidate()
    }

    private fun tri(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        val p = Path()
        p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.close()
        c.drawPath(p, fill)
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f
        if (s <= 0f) return
        c.save()
        c.translate((width - 24 * s) / 2f, (height - 24 * s) / 2f)
        c.scale(s, s)
        fill.color = color
        line.color = color
        when (kind) {
            "swap" -> {
                c.drawLine(4f, 8f, 19f, 8f, line); c.drawLine(15f, 4f, 19f, 8f, line); c.drawLine(15f, 12f, 19f, 8f, line)
                c.drawLine(20f, 16f, 5f, 16f, line); c.drawLine(9f, 12f, 5f, 16f, line); c.drawLine(9f, 20f, 5f, 16f, line)
            }
            "karaoke" -> {
                // 2 cum not nhac + micro nghieng 45 do (dau micro huong len phai), ve theo hinh mau
                fun note(ox: Float, oy: Float) {
                    c.drawCircle(ox + 4.5f, oy + 9f, 1.9f, fill)
                    c.drawCircle(ox + 9.5f, oy + 9f, 1.9f, fill)
                    c.drawRect(ox + 5.5f, oy + 3.2f, ox + 6.5f, oy + 9f, fill)
                    c.drawRect(ox + 10.5f, oy + 3.2f, ox + 11.5f, oy + 9f, fill)
                    c.drawRect(ox + 5.5f, oy + 3.2f, ox + 11.5f, oy + 4.4f, fill)
                }
                note(0f, 0f)
                note(10f, 9.8f)
                c.save()
                c.rotate(45f, 12f, 12f)
                val gaps = Path()
                gaps.addRect(7f, 3.9f, 17f, 4.7f, Path.Direction.CW)
                gaps.addRect(7f, 6.3f, 17f, 7.1f, Path.Direction.CW)
                gaps.addCircle(12f, 14.2f, 1.1f, Path.Direction.CW)
                c.clipPath(gaps, Region.Op.DIFFERENCE)
                c.drawCircle(12f, 5.6f, 4.2f, fill)
                c.drawRoundRect(RectF(9.4f, 10.4f, 14.6f, 18.4f), 1.2f, 1.2f, fill)
                c.drawRect(10.8f, 18.4f, 13.2f, 19.8f, fill)
                c.restore()
            }
            "play" -> tri(c, 7f, 4f, 20f, 12f, 7f, 20f)
            "pause" -> { c.drawRect(6f, 4f, 10.5f, 20f, fill); c.drawRect(13.5f, 4f, 18f, 20f, fill) }
            "next" -> { tri(c, 5f, 5f, 15f, 12f, 5f, 19f); c.drawRect(16.5f, 5f, 19.5f, 19f, fill) }
            "prev" -> { tri(c, 19f, 5f, 9f, 12f, 19f, 19f); c.drawRect(4.5f, 5f, 7.5f, 19f, fill) }
            "rew" -> { tri(c, 11f, 5f, 2.5f, 12f, 11f, 19f); tri(c, 21.5f, 5f, 13f, 12f, 21.5f, 19f) }
            "ff" -> { tri(c, 2.5f, 5f, 11f, 12f, 2.5f, 19f); tri(c, 13f, 5f, 21.5f, 12f, 13f, 19f) }
            "fullscreen" -> {
                val p = Path()
                p.moveTo(4f, 9f); p.lineTo(4f, 4f); p.lineTo(9f, 4f)
                p.moveTo(15f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 9f)
                p.moveTo(20f, 15f); p.lineTo(20f, 20f); p.lineTo(15f, 20f)
                p.moveTo(9f, 20f); p.lineTo(4f, 20f); p.lineTo(4f, 15f)
                c.drawPath(p, line)
            }
            "search" -> { c.drawCircle(10.5f, 10.5f, 6f, line); c.drawLine(15f, 15f, 20f, 20f, line) }
            "mic" -> {
                c.drawRoundRect(RectF(9f, 3f, 15f, 14f), 3f, 3f, fill)
                c.drawArc(RectF(5.5f, 6f, 18.5f, 19f), 0f, 180f, false, line)
                c.drawLine(12f, 19f, 12f, 22f, line)
            }
            "heart" -> {
                val h = Path()
                h.moveTo(12f, 21f)
                h.cubicTo(5f, 15.5f, 2.5f, 11.5f, 2.5f, 8.2f)
                h.cubicTo(2.5f, 5.5f, 4.6f, 3.5f, 7.2f, 3.5f)
                h.cubicTo(9.2f, 3.5f, 11f, 4.6f, 12f, 6.4f)
                h.cubicTo(13f, 4.6f, 14.8f, 3.5f, 16.8f, 3.5f)
                h.cubicTo(19.4f, 3.5f, 21.5f, 5.5f, 21.5f, 8.2f)
                h.cubicTo(21.5f, 11.5f, 19f, 15.5f, 12f, 21f)
                h.close()
                c.drawPath(h, fill)
            }
            "plus" -> { c.drawLine(12f, 5f, 12f, 19f, line); c.drawLine(5f, 12f, 19f, 12f, line) }
            "dot" -> c.drawCircle(12f, 12f, 6f, fill)
            "eq" -> { c.drawRect(4f, 11f, 8f, 20f, fill); c.drawRect(10f, 4f, 14f, 20f, fill); c.drawRect(16f, 8f, 20f, 20f, fill) }
            "note" -> {
                c.drawCircle(8f, 18f, 3.5f, fill)
                c.drawRect(10.5f, 4f, 12.5f, 18f, fill)
                tri(c, 12.5f, 4f, 19f, 8f, 12.5f, 10f)
            }
            "wifioff" -> {
                for (r in floatArrayOf(4f, 8f, 12f)) {
                    c.drawArc(RectF(12f - r, 19f - r, 12f + r, 19f + r), -135f, 90f, false, line)
                }
                c.drawCircle(12f, 19f, 1.6f, fill)
                val sv = line.strokeWidth
                line.strokeWidth = 3.2f
                c.drawLine(3.5f, 3.5f, 20.5f, 20.5f, line)
                line.strokeWidth = sv
            }
            "refresh" -> {
                c.drawArc(RectF(4.5f, 4.5f, 19.5f, 19.5f), -60f, 280f, false, line)
                tri(c, 17.5f, 1.8f, 21.5f, 8.6f, 13.5f, 7.8f)
            }
            "dice" -> {
                // Xuc xac to, ro: khoi vuong bo goc, 5 cham tron KHOET RONG (lo thung) de nhin ro tren nen mau
                val d = Path()
                d.fillType = Path.FillType.EVEN_ODD
                d.addRoundRect(RectF(2f, 2f, 22f, 22f), 5f, 5f, Path.Direction.CW)
                d.addCircle(7.6f, 7.6f, 2.1f, Path.Direction.CW)
                d.addCircle(16.4f, 7.6f, 2.1f, Path.Direction.CW)
                d.addCircle(12f, 12f, 2.1f, Path.Direction.CW)
                d.addCircle(7.6f, 16.4f, 2.1f, Path.Direction.CW)
                d.addCircle(16.4f, 16.4f, 2.1f, Path.Direction.CW)
                c.drawPath(d, fill)
            }
            "wifi" -> {
                for (r in floatArrayOf(4f, 8f, 12f)) {
                    c.drawArc(RectF(12f - r, 19f - r, 12f + r, 19f + r), -135f, 90f, false, line)
                }
                c.drawCircle(12f, 19f, 1.6f, fill)
            }
            "lan" -> {
                c.drawRect(4f, 5f, 20f, 13f, line)
                c.drawLine(12f, 13f, 12f, 18f, line)
                c.drawLine(7f, 18f, 17f, 18f, line)
            }
            "vdown", "vup" -> {
                c.drawRect(2.5f, 9f, 6.5f, 15f, fill)
                val sp = Path()
                sp.moveTo(6.5f, 9f); sp.lineTo(12f, 4.5f); sp.lineTo(12f, 19.5f); sp.lineTo(6.5f, 15f); sp.close()
                c.drawPath(sp, fill)
                c.drawLine(15f, 12f, 21.5f, 12f, line)
                if (kind == "vup") c.drawLine(18.25f, 8.75f, 18.25f, 15.25f, line)
            }
            "folder" -> {
                val f = Path()
                f.moveTo(3f, 6f); f.lineTo(10f, 6f); f.lineTo(12.5f, 9f); f.lineTo(21f, 9f)
                f.lineTo(21f, 19f); f.lineTo(3f, 19f); f.close()
                c.drawPath(f, fill)
            }
            "download" -> {
                c.drawLine(12f, 4f, 12f, 15f, line)
                val a = Path()
                a.moveTo(7f, 10.5f); a.lineTo(12f, 15.5f); a.lineTo(17f, 10.5f)
                c.drawPath(a, line)
                c.drawLine(5f, 20f, 19f, 20f, line)
            }
            "qr" -> {
                c.drawRect(3.5f, 3.5f, 10f, 10f, line)
                c.drawRect(14f, 3.5f, 20.5f, 10f, line)
                c.drawRect(3.5f, 14f, 10f, 20.5f, line)
                c.drawRect(5.8f, 5.8f, 7.7f, 7.7f, fill)
                c.drawRect(16.3f, 5.8f, 18.2f, 7.7f, fill)
                c.drawRect(5.8f, 16.3f, 7.7f, 18.2f, fill)
                c.drawRect(14f, 14f, 16.5f, 16.5f, fill)
                c.drawRect(18f, 14f, 20.5f, 16.5f, fill)
                c.drawRect(14f, 18f, 16.5f, 20.5f, fill)
                c.drawRect(18f, 18f, 20.5f, 20.5f, fill)
            }
            "up", "down" -> {
                val dir = if (kind == "up") -1f else 1f
                val y0 = 12f - dir * 7f
                val y1 = 12f + dir * 7f
                c.drawLine(12f, y0, 12f, y1, line)
                val a = Path()
                a.moveTo(6.5f, y1 - dir * 6f); a.lineTo(12f, y1); a.lineTo(17.5f, y1 - dir * 6f)
                c.drawPath(a, line)
            }
            "trash" -> {
                c.drawRect(4f, 5f, 20f, 7.2f, fill)
                c.drawRect(9f, 3f, 15f, 5f, fill)
                val t = Path()
                t.moveTo(6f, 8.5f); t.lineTo(18f, 8.5f); t.lineTo(17f, 21f); t.lineTo(7f, 21f); t.close()
                c.drawPath(t, fill)
            }
            "replay" -> {
                c.drawArc(RectF(5f, 5f, 19f, 19f), -60f, 300f, false, line)
                tri(c, 12f, 3.6f, 9.6f, 9.2f, 6.2f, 2.6f)
            }
            "repeat", "repeat1" -> {
                val top = Path()
                top.moveTo(4f, 13f); top.lineTo(4f, 11f); top.quadTo(4f, 7f, 8f, 7f); top.lineTo(16.5f, 7f)
                c.drawPath(top, line)
                tri(c, 16f, 3.5f, 21f, 7f, 16f, 10.5f)
                val bot = Path()
                bot.moveTo(20f, 11f); bot.lineTo(20f, 13f); bot.quadTo(20f, 17f, 16f, 17f); bot.lineTo(7.5f, 17f)
                c.drawPath(bot, line)
                tri(c, 8f, 13.5f, 3f, 17f, 8f, 20.5f)
                if (kind == "repeat1") {
                    c.drawLine(12.4f, 10f, 12.4f, 14.2f, line)
                    c.drawLine(11f, 11.2f, 12.4f, 10f, line)
                }
            }
            "chevron" -> {
                val a = Path()
                a.moveTo(6f, 9f); a.lineTo(12f, 15f); a.lineTo(18f, 9f)
                c.drawPath(a, line)
            }
            "close" -> { c.drawLine(6f, 6f, 18f, 18f, line); c.drawLine(18f, 6f, 6f, 18f, line) }
            "check" -> {
                val a = Path()
                a.moveTo(5f, 12.5f); a.lineTo(10f, 17.5f); a.lineTo(19f, 7f)
                c.drawPath(a, line)
            }
            "contrast" -> {
                c.drawCircle(12f, 12f, 8.5f, line)
                val h = Path()
                h.moveTo(12f, 3.5f)
                h.arcTo(RectF(3.5f, 3.5f, 20.5f, 20.5f), -90f, 180f)
                h.close()
                c.drawPath(h, fill)
            }
            "gear" -> {
                c.drawCircle(12f, 12f, 4f, line)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x1 = 12f + (7f * Math.cos(a)).toFloat()
                    val y1 = 12f + (7f * Math.sin(a)).toFloat()
                    val x2 = 12f + (9.5f * Math.cos(a)).toFloat()
                    val y2 = 12f + (9.5f * Math.sin(a)).toFloat()
                    c.drawLine(x1, y1, x2, y2, line)
                }
            }
            "queue", "queue_off" -> {
                c.drawLine(3f, 6f, 15f, 6f, line)
                c.drawLine(3f, 12f, 15f, 12f, line)
                c.drawLine(3f, 18f, 10f, 18f, line)
                tri(c, 15f, 13.5f, 15f, 21.5f, 21.5f, 17.5f)
                if (kind == "queue_off") c.drawLine(4f, 20.5f, 20f, 3.5f, line)
            }
            "top" -> {
                c.drawLine(5f, 4f, 19f, 4f, line)
                c.drawLine(12f, 20f, 12f, 9f, line)
                val a = Path()
                a.moveTo(6.5f, 14f); a.lineTo(12f, 8.5f); a.lineTo(17.5f, 14f)
                c.drawPath(a, line)
            }
            "queue_add" -> {
                c.drawLine(3f, 6f, 21f, 6f, line)
                c.drawLine(3f, 12f, 12f, 12f, line)
                c.drawLine(3f, 18f, 12f, 18f, line)
                c.drawLine(18f, 12.5f, 18f, 21.5f, line)
                c.drawLine(13.5f, 17f, 22.5f, 17f, line)
            }
            "power" -> {
                val a = Path()
                a.addArc(RectF(4.5f, 4.5f, 19.5f, 19.5f), -60f, 300f)
                c.drawPath(a, line)
                c.drawLine(12f, 3f, 12f, 11.5f, line)
            }
        }
        c.restore()
    }
}

/** Thanh tien trinh bo tron. */
class BarView(ctx: Context) : View(ctx) {
    var trackColor = 0xFF2A2A38.toInt()
        set(v) { field = v; invalidate() }
    var frac = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        p.color = trackColor
        c.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, p)
        if (frac > 0f) {
            p.color = 0xFFFF1744.toInt()
            c.drawRoundRect(RectF(0f, 0f, maxOf(h, w * frac), h), h / 2, h / 2, p)
        }
    }
}

/** Thanh truot am luong: ray + phan do + nut tron trang. */
class SliderView(ctx: Context) : View(ctx) {
    var trackColor = 0xFF2A2A38.toInt()
    var knobColor = Color.WHITE
    var frac = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val th = h * 0.2f
        val cy = h / 2f
        val r = h * 0.3f
        val x = r + (w - 2 * r) * frac
        p.color = trackColor
        c.drawRoundRect(RectF(0f, cy - th / 2, w, cy + th / 2), th / 2, th / 2, p)
        p.color = 0xFFFF1744.toInt()
        c.drawRoundRect(RectF(0f, cy - th / 2, x, cy + th / 2), th / 2, th / 2, p)
        p.color = knobColor
        c.drawCircle(x, cy, r, p)
    }
}
