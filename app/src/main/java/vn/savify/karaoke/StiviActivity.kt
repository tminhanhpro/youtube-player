package vn.savify.karaoke

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream

/**
 * Che do 4: STIVI - xem truyen hinh truc tuyen (giao dien HTML trong assets/stivi), chay trong WebView o man hinh rieng.
 * Doi che do trong menu STivi -> Host.switchMode(); Back o man xem -> bang hoi thoat do -> Host.exit() -> quay ve app.
 * Khong can thu vien ngoai: file trong assets duoc cap qua shouldInterceptRequest tai https://appassets.androidplatform.net/stivi/...
 */
@Suppress("DEPRECATION")
class StiviActivity : Activity() {

    private var web: WebView? = null
    private var banner: NetBanner? = null

    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val START = "https://$HOST/stivi/index.html"
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        setContentView(root)
        hideSystemBars()

        val w = try { WebView(this) } catch (e: Throwable) { null }
        if (w == null) {
            // Mot so box TV khong co WebView
            val t = TextView(this)
            t.text = "Máy này không có WebView nên không mở được chế độ STIVI.\nBấm Back để quay lại."
            t.setTextColor(Color.WHITE)
            t.textSize = 22f
            t.gravity = Gravity.CENTER
            root.addView(t, FrameLayout.LayoutParams(-1, -1))
            return
        }
        web = w
        w.setBackgroundColor(Color.BLACK)
        val st = w.settings
        st.javaScriptEnabled = true
        st.domStorageEnabled = true
        st.mediaPlaybackRequiresUserGesture = false
        st.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW   // trang https nap link phat http
        st.useWideViewPort = true            // trang khai bao width=1920
        st.loadWithOverviewMode = true
        st.allowFileAccess = false
        w.isFocusable = true
        w.isFocusableInTouchMode = true
        w.addJavascriptInterface(Host(), "AndroidHost")
        // Khong de WebView ve nut play tron den mac dinh khi video dang tai: poster trong suot (nen la wallpaper cua trang)
        w.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun getDefaultVideoPoster(): android.graphics.Bitmap =
                android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url
                if (u.host != HOST) return null
                return serveAsset(u.path ?: "")
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                // STivi cu doi che do bang location.href = '../index.html' -> ve app
                if (u.host == HOST && (u.path ?: "") == "/index.html") { finish(); return true }
                return false
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Toast.makeText(this@StiviActivity, "STIVI bị dừng, thử mở lại", Toast.LENGTH_LONG).show()
                finish()
                return true
            }
        }
        root.addView(w, FrameLayout.LayoutParams(-1, -1))
        w.loadUrl(START)
        w.requestFocus()
        banner = NetBanner(this) { auto -> reloadStivi(auto) }
    }

    /**
     * F5 cho STIVI. Bam tay: tai lai trang tu dau (nho kenh cuoi, tai lai danh sach kenh/EPG).
     * Tu dong khi co mang lai: mat mang >= 10 giay thi tai lai trang; mat ngan hon thi chi bao trang
     * "da co mang" de kenh loi tu phat lai (STIVI tu lam viec nay).
     */
    private fun reloadStivi(auto: Boolean) {
        val w = web ?: return
        if (auto && (banner?.lastDownMs ?: 0L) < 10_000L) {
            w.evaluateJavascript("window.dispatchEvent(new Event('online'))", null)
            return
        }
        try { w.loadUrl(START) } catch (e: Throwable) {
            try { w.reload() } catch (e2: Throwable) { }
        }
    }

    override fun onStart() {
        super.onStart()
        banner?.start()
    }

    override fun onStop() {
        banner?.stop()
        super.onStop()
    }

    private fun serveAsset(path: String): WebResourceResponse {
        val p = path.trimStart('/')
        return try {
            val ext = p.substringAfterLast('.', "").lowercase()
            val mime = when (ext) {
                "html" -> "text/html"
                "js" -> "application/javascript"
                "css" -> "text/css"
                "json" -> "application/json"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                "m3u8", "m3u" -> "application/vnd.apple.mpegurl"
                else -> "application/octet-stream"
            }
            val enc = if (mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json") || mime.contains("mpegurl")) "utf-8" else null
            WebResourceResponse(mime, enc, assets.open(p))
        } catch (e: Throwable) {
            WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
    }

    /** Cau noi JS -> Android (ten "AndroidHost", xem assets/stivi/js/android.js va app.js). */
    inner class Host {
        @JavascriptInterface
        fun exit() { runOnUiThread { finish() } }

        /** Back o man xem: hop thoat chung 4 che do (O LAI, LAM MOI, 3 che do con lai, THOAT APP). */
        @JavascriptInterface
        fun confirmExit() { runOnUiThread { showExitBox() } }

        @JavascriptInterface
        fun switchMode(id: String) {
            runOnUiThread {
                when (id) {
                    "music" -> { Settings(this@StiviActivity).uiMode = "music"; finish() }
                    "youtube" -> { Settings(this@StiviActivity).uiMode = "yt"; finish() }
                    "karaoke" -> {
                        try {
                            startActivity(Intent(this@StiviActivity, vn.savify.skaraoke.MainActivity::class.java))
                        } catch (e: Throwable) {
                            Toast.makeText(this@StiviActivity, "Không mở được chế độ KARAOKE", Toast.LENGTH_LONG).show()
                        }
                        finish()
                    }
                    else -> { }
                }
            }
        }
    }

    private var exitBoxShowing = false

    private fun showExitBox() {
        if (exitBoxShowing || isFinishing || isDestroyed) return
        exitBoxShowing = true
        ExitDialog.show(
            this, ExitDialog.STIVI,
            onRefresh = { reloadStivi(false) },
            onSwitch = { id -> Host().switchMode(if (id == ExitDialog.STUBE) "youtube" else id) },
            onQuit = {
                try { stopService(Intent(this, KaraokeService::class.java)) } catch (e: Throwable) { }
                try { stopService(Intent(this, vn.savify.skaraoke.KaraokeService::class.java)) } catch (e: Throwable) { }
                finishAndRemoveTask()
            },
            onDismiss = { exitBoxShowing = false }
        )
    }

    private fun sendKey(code: Int) {
        web?.evaluateJavascript("window.stiviKey && stiviKey($code)", null)
    }

    /** Doi phim remote Android sang ma phim cua STivi (Tizen). */
    private fun mapKey(k: Int): Int = when (k) {
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> 10009
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> 427
        KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> 428
        KeyEvent.KEYCODE_PROG_RED -> 403
        KeyEvent.KEYCODE_PROG_GREEN -> 404
        KeyEvent.KEYCODE_PROG_YELLOW -> 405
        KeyEvent.KEYCODE_PROG_BLUE -> 406
        KeyEvent.KEYCODE_MENU -> 406        // MENU = Cai dat (giong phim Xanh duong)
        KeyEvent.KEYCODE_INFO -> 457        // INFO = nhat ky may (STivi)
        else -> 0
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (banner?.handleKey(event) == true) return true   // F5 / REFRESH / giu OK khi mat mang
        val code = mapKey(event.keyCode)
        if (code != 0 && web != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) sendKey(code)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onBackPressed() {
        if (web != null) sendKey(10009) else finish()
    }

    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        try {
            web?.let {
                it.loadUrl("about:blank")
                it.removeJavascriptInterface("AndroidHost")
                it.destroy()
            }
        } catch (e: Throwable) { }
        web = null
        super.onDestroy()
    }
}
