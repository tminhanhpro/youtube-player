package vn.savify.karaoke

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Thanh thong bao MANG to, ro rang o dau man hinh, dung chung cho moi che do.
 *  - DO  : dang mat mang -> neu ro nguyen nhan + dong ho dem + cach tai lai.
 *  - XANH: da co mang lai (cung Wi-Fi hay Wi-Fi khac) -> tu dong tai lai app.
 * F5 nhanh: phim F5 / REFRESH, hoac GIU phim OK ~1 giay khi thanh do dang hien, hoac bam nut tren thanh.
 * Moi Activity chi can: start() trong onStart, stop() trong onStop, va goi handleKey() dau dispatchKeyEvent.
 */
class NetBanner(private val act: Activity, private val refresh: (auto: Boolean) -> Unit) : NetWatch.Listener {
    private val h = Handler(Looper.getMainLooper())
    private var box: FrameLayout? = null
    private lateinit var panel: LinearLayout
    private lateinit var icon: IconView
    private lateinit var titleTv: TextView
    private lateinit var detailTv: TextView
    private lateinit var timerTv: TextView
    private lateinit var hintTv: TextView
    private lateinit var btn: TextView
    private var started = false
    private var downShown = false
    private var holdFired = false

    /** Thoi gian mat mang lan gan nhat (ms) - de che do nao muon chi tai lai khi mat mang du lau. */
    var lastDownMs = 0L
        private set

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, act.resources.displayMetrics).toInt()

    private fun tv(size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(act)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        t.setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
        return t
    }

    private fun build() {
        if (box != null) return
        val b = FrameLayout(act)
        b.visibility = View.GONE
        b.isFocusable = false
        b.elevation = dp(200f).toFloat()

        panel = LinearLayout(act)
        panel.orientation = LinearLayout.HORIZONTAL
        panel.gravity = Gravity.CENTER_VERTICAL
        panel.setPadding(dp(24f), dp(34f), dp(24f), dp(14f))   // chua cho cho thanh trang thai / mep TV

        icon = IconView(act, "wifioff", Color.WHITE)
        panel.addView(icon, LinearLayout.LayoutParams(dp(64f), dp(64f)).also { it.rightMargin = dp(18f) })

        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        titleTv = tv(34f, Color.WHITE, true)
        detailTv = tv(21f, Color.WHITE, false)
        timerTv = tv(21f, 0xFFFFEB3B.toInt(), true)
        hintTv = tv(19f, 0xFFFFE0E0.toInt(), false)
        col.addView(titleTv)
        col.addView(detailTv)
        col.addView(timerTv)
        col.addView(hintTv)
        panel.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

        btn = tv(24f, Color.WHITE, true)
        btn.text = "↻  TẢI LẠI NGAY (F5)"
        btn.gravity = Gravity.CENTER
        btn.setPadding(dp(22f), dp(14f), dp(22f), dp(14f))
        btn.isFocusable = true
        btn.isFocusableInTouchMode = false
        btn.isClickable = true
        btn.background = pill(0x33FFFFFF, 0x00000000)
        btn.setOnFocusChangeListener { v, f -> v.background = if (f) pill(0x55FFFFFF, Color.WHITE) else pill(0x33FFFFFF, 0x00000000) }
        btn.setOnClickListener { doRefresh(false) }
        panel.addView(btn, LinearLayout.LayoutParams(-2, -2).also { it.leftMargin = dp(16f) })

        b.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        act.addContentView(b, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        box = b
    }

    private fun pill(fill: Int, stroke: Int): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(30f).toFloat()
        g.setColor(fill)
        if (stroke != 0) g.setStroke(dp(3f), stroke)
        return g
    }

    private fun bg(color: Int) {
        val g = GradientDrawable()
        g.setColor(color)
        g.setStroke(dp(4f), 0x66FFFFFF)
        panel.background = g
    }

    fun start() {
        if (started) return
        started = true
        build()
        NetWatch.init(act)
        NetWatch.addListener(this)
        NetWatch.attach()
        if (!NetWatch.isUp()) onDown(NetWatch.kind, NetWatch.title, NetWatch.detail)
    }

    fun stop() {
        if (!started) return
        started = false
        NetWatch.removeListener(this)
        NetWatch.detach()
        h.removeCallbacksAndMessages(null)
        box?.visibility = View.GONE
        downShown = false
    }

    // ------------------------------------------------------------ NetWatch.Listener

    override fun onDown(kind: NetWatch.Kind, title: String, detail: String) {
        val b = box ?: return
        h.removeCallbacks(hideRun)
        downShown = true
        bg(0xF2B71C1C.toInt())
        icon.set("wifioff", Color.WHITE)
        titleTv.text = title
        detailTv.text = detail
        hintTv.text = "App sẽ TỰ ĐỘNG tải lại khi có mạng. Muốn thử ngay: bấm F5, hoặc GIỮ nút OK 1 giây."
        btn.visibility = View.VISIBLE
        timerTv.visibility = View.VISIBLE
        updateTimer()
        b.visibility = View.VISIBLE
        b.bringToFront()
        h.removeCallbacks(timerRun)
        h.postDelayed(timerRun, 1000L)
    }

    override fun onUp(changedNetwork: Boolean, downMs: Long) {
        val b = box ?: return
        lastDownMs = downMs
        h.removeCallbacks(timerRun)
        h.removeCallbacks(hideRun)
        downShown = false
        bg(0xF2157A2E.toInt())
        icon.set("wifi", Color.WHITE)
        titleTv.text = "ĐÃ CÓ MẠNG LẠI"
        val sec = downMs / 1000L
        detailTv.text = (if (changedNetwork) "TV đã nối sang mạng / Wi-Fi khác. " else "TV đã nối lại mạng cũ. ") +
            "Mất mạng " + fmt(sec) + ". Đang tải lại app…"
        timerTv.visibility = View.GONE
        hintTv.text = ""
        btn.visibility = View.GONE
        b.visibility = View.VISIBLE
        b.bringToFront()
        // Cho DHCP/DNS on dinh ~1.5 giay roi tu dong tai lai
        h.postDelayed({ if (started) refresh(true) }, 1500L)
        h.postDelayed(hideRun, 6000L)
    }

    private val hideRun = Runnable { if (!downShown) box?.visibility = View.GONE }

    private val timerRun = object : Runnable {
        override fun run() {
            if (!downShown) return
            updateTimer()
            h.postDelayed(this, 1000L)
        }
    }

    private fun updateTimer() {
        val since = NetWatch.downSince
        val sec = if (since > 0) (SystemClock.elapsedRealtime() - since) / 1000L else 0L
        timerTv.text = "Đã mất mạng: " + fmt(sec)
    }

    private fun fmt(sec: Long): String = if (sec < 60) "$sec giây" else "${sec / 60} phút ${sec % 60} giây"

    // ------------------------------------------------------------ F5

    /** Tai lai nhanh. Dung duoc ca khi dang co mang (phuc hoi khi app bi dung hinh/treo). */
    fun doRefresh(auto: Boolean) {
        NetWatch.recheckNow()
        refresh(auto)
        if (!auto && !downShown) flash("ĐÃ TẢI LẠI (F5)", "App đang tải lại từ đầu ở chế độ hiện tại…")
    }

    private fun flash(t: String, d: String) {
        val b = box ?: return
        h.removeCallbacks(hideRun)
        bg(0xF2155A8A.toInt())
        icon.set("refresh", Color.WHITE)
        titleTv.text = t
        detailTv.text = d
        timerTv.visibility = View.GONE
        hintTv.text = ""
        btn.visibility = View.GONE
        b.visibility = View.VISIBLE
        b.bringToFront()
        h.postDelayed(hideRun, 2500L)
    }

    /**
     * Goi dau dispatchKeyEvent cua Activity. Tra true neu da xu ly phim.
     * F5 / REFRESH: luon tai lai. GIU OK (khi thanh do dang hien): tai lai.
     */
    fun handleKey(e: KeyEvent): Boolean {
        val k = e.keyCode
        if (k == KeyEvent.KEYCODE_F5 || k == 285 /* KEYCODE_REFRESH */) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) doRefresh(false)
            return true
        }
        if (downShown && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                if (e.repeatCount >= 6 && !holdFired) {   // giu ~1 giay
                    holdFired = true
                    doRefresh(false)
                    return true
                }
                if (holdFired) return true
            } else if (e.action == KeyEvent.ACTION_UP) {
                if (holdFired) { holdFired = false; return true }
            }
        }
        return false
    }
}
