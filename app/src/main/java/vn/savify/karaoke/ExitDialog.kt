package vn.savify.karaoke

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Hop thong bao THOAT dung chung cho ca 4 che do (MUSIC, STUBE, KARAOKE, STIVI):
 * nen DO phu kin man hinh, chu rat lon, 6 nut:
 *   O LAI | LAM MOI (F5) | 3 che do con lai | THOAT APP.
 * Back khi dang hien = O LAI.
 */
object ExitDialog {
    const val MUSIC = "music"
    const val STUBE = "stube"
    const val KARAOKE = "karaoke"
    const val STIVI = "stivi"

    private val NAMES = linkedMapOf(MUSIC to "MUSIC", STUBE to "STUBE", KARAOKE to "KARAOKE", STIVI to "STIVI")

    fun show(
        act: Activity,
        current: String,
        onRefresh: () -> Unit,
        onSwitch: (String) -> Unit,
        onQuit: () -> Unit,
        onDismiss: () -> Unit
    ): Dialog {
        val sc = (act.resources.displayMetrics.widthPixels / 1920f).coerceIn(0.4f, 2.5f)
        fun q(v: Int) = (v * sc).toInt()
        fun rr(color: Int, r: Int, stroke: Int, ring: Int) = GradientDrawable().also {
            it.setColor(color)
            it.cornerRadius = q(r).toFloat()
            if (stroke > 0) it.setStroke(q(stroke), ring)
        }
        fun tv(t: String, px: Int, color: Int): TextView = TextView(act).also {
            it.text = t
            it.setTextColor(color)
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, q(px).toFloat())
            it.typeface = Typeface.DEFAULT_BOLD
            it.gravity = Gravity.CENTER
        }
        fun btn(label: String, px: Int, bg: Int, fg: Int, go: () -> Unit): TextView {
            val b = tv(label, px, fg)
            b.isFocusable = true
            b.isClickable = true
            b.background = rr(bg, 22, 4, Color.WHITE)
            b.setOnFocusChangeListener { v, f ->
                val t = v as TextView
                if (f) {
                    t.background = rr(0xFFFFEB3B.toInt(), 22, 8, Color.BLACK)
                    t.setTextColor(Color.BLACK)
                } else {
                    t.background = rr(bg, 22, 4, Color.WHITE)
                    t.setTextColor(fg)
                }
            }
            b.setOnClickListener { go() }
            return b
        }

        val d = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        val card = LinearLayout(act)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.background = rr(0xFF7F0000.toInt(), 32, 8, Color.WHITE)
        card.setPadding(q(56), q(36), q(56), q(40))

        val logo = ImageView(act)
        logo.setImageResource(R.drawable.logo_mark)
        logo.adjustViewBounds = true
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        card.addView(logo, LinearLayout.LayoutParams(-2, q(120)))
        card.addView(tv("THOÁT HAY ĐỔI CHẾ ĐỘ?", 64, Color.WHITE), LinearLayout.LayoutParams(-1, -2))
        card.addView(
            tv("Đang ở chế độ: " + (NAMES[current] ?: ""), 38, 0xFFFFE3E3.toInt()),
            LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(6) }
        )

        // Hang 1: O LAI | LAM MOI
        val stay = btn("Ở LẠI", 56, Color.WHITE, 0xFFD32F2F.toInt()) { d.dismiss() }
        val refresh = btn("LÀM MỚI (F5)", 56, 0xFFEF6C00.toInt(), Color.WHITE) { d.dismiss(); onRefresh() }
        val row1 = LinearLayout(act)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.addView(stay, LinearLayout.LayoutParams(0, q(120), 1f).also { it.rightMargin = q(20) })
        row1.addView(refresh, LinearLayout.LayoutParams(0, q(120), 1f))
        card.addView(row1, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(28) })

        // Hang 2: 3 che do con lai
        card.addView(
            tv("CHUYỂN SANG CHẾ ĐỘ KHÁC", 32, 0xFFFFCDD2.toInt()),
            LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(26) }
        )
        val row2 = LinearLayout(act)
        row2.orientation = LinearLayout.HORIZONTAL
        val others = NAMES.keys.filter { it != current }
        for ((i, id) in others.withIndex()) {
            val b = btn(NAMES[id] ?: id, 50, 0xFF1565C0.toInt(), Color.WHITE) { d.dismiss(); onSwitch(id) }
            row2.addView(b, LinearLayout.LayoutParams(0, q(120), 1f).also { if (i < others.size - 1) it.rightMargin = q(16) })
        }
        card.addView(row2, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(12) })

        // Hang 3: THOAT APP
        val quit = btn("THOÁT APP", 52, 0xFFE53935.toInt(), Color.WHITE) { d.dismiss(); onQuit() }
        card.addView(quit, LinearLayout.LayoutParams(-1, q(110)).also { it.topMargin = q(28) })

        val wrap = FrameLayout(act)
        wrap.addView(
            card,
            FrameLayout.LayoutParams((act.resources.displayMetrics.widthPixels * 0.78f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        d.setContentView(wrap)
        d.setCancelable(true)
        d.setOnDismissListener { onDismiss() }
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(0xF2D32F2F.toInt()))   // nen DO phu kin man hinh
            w.setDimAmount(0f)
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        }
        d.show()
        stay.post { stay.requestFocus() }
        return d
    }
}
