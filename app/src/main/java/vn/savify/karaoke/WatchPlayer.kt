package vn.savify.karaoke

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Cach phat cuoi cung: mo trang xem m.youtube.com trong WebView (giong trinh duyet, KHONG phai khung nhung),
 * nen video bi chan nhung van xem duoc. Quang cao cua YouTube duoc de chay binh thuong.
 * [bridge] la doi tuong KBridge (state / ended / error / pos) dung chung voi IFrame.
 */
class WatchPlayer(private val ctx: Context, private val box: FrameLayout, private val bridge: Any) {
    private var web: WebView? = null
    private var id = ""
    private var key = ""
    private var start = 0
    private var paused = false
    private var volume = 100

    var active = false
        private set

    private var stuck = 0
    private var taps = 0

    /**
     * Moi giay: chen lai script neu trang chua co (trang tai cham / tu tai lai), va neu video van dung
     * sau 3 giay thi cham vao giua man hinh (giong nguoi dung bam Play). Toi da 3 lan moi video.
     */
    private val watchdog = object : Runnable {
        override fun run() {
            val w = web ?: return
            if (!active) return
            if (w.url?.contains("watch") == true) w.evaluateJavascript(script()) { r ->
                stuck = if (r == "\"stuck\"") stuck + 1 else 0
                if (stuck >= 3 && taps < 3 && active && !paused && w.visibility == View.VISIBLE) {
                    stuck = 0
                    taps++
                    tapCenter(w)
                }
            }
            w.postDelayed(this, 1000)
        }
    }


    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
    fun load(videoId: String, itemKey: String, startSec: Int): Boolean = try {
        id = videoId
        key = itemKey
        start = startSec
        paused = false
        val w = web ?: WebView(ctx).also { w ->
            w.setBackgroundColor(Color.BLACK)
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.mediaPlaybackRequiresUserGesture = false
            w.settings.allowFileAccess = false
            w.settings.allowContentAccess = false
            w.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            w.isFocusable = false
            // Bo qua trang hoi dong y cookie
            CookieManager.getInstance().setCookie("https://youtube.com", "SOCS=CAI; Domain=.youtube.com; Path=/; Secure")
            w.webViewClient = object : WebViewClient() {
                // Chi cho di trong youtube.com (khong mo quang cao / app ngoai)
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host ?: return true
                    return request.isForMainFrame && host != "youtube.com" && !host.endsWith(".youtube.com")
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    if (!active || url == null || !url.contains("watch")) return
                    view.evaluateJavascript(script(), null)   // watchdog chen lai neu lan nay qua som
                }
            }
            w.addJavascriptInterface(bridge, "KBridge")
            box.addView(w, 1, FrameLayout.LayoutParams(-1, -1))
            web = w
        }
        active = true
        w.visibility = View.VISIBLE
        w.onResume()
        w.loadUrl("https://m.youtube.com/watch?v=$id&t=${start}s")
        stuck = 0
        taps = 0
        w.removeCallbacks(watchdog)
        w.postDelayed(watchdog, 1000)
        true
    } catch (e: Throwable) {   // may khong co WebView
        CrashLog.soft("WATCH", e)
        false
    }

    /** Chay moi 0,5 giay trong trang: phong video day khung, giu dung phat/dung, bao vi tri va het bai. */
    private fun script(): String = """
(function () {
  if (window.kTimer) return window.kState;
  window.kState = 'ok';
  window.kPaused = $paused; window.kVol = $volume;
  var key = '$key', id = '$id', started = false, done = false, n = 0;
  var css = document.createElement('style');
  css.textContent = '#player-container-id,.html5-video-player{position:fixed!important;top:0!important;left:0!important;' +
    'width:100vw!important;height:100vh!important;z-index:2147483647!important;background:#000!important}' +
    '.html5-video-container,video{position:absolute!important;top:0!important;left:0!important;width:100%!important;height:100%!important}' +
    'video{object-fit:contain!important}';
  document.head.appendChild(css);
  window.kTimer = setInterval(function () {
    if (done) return;
    var moved = location.search.indexOf(id) < 0;
    var v = document.querySelector('video');
    // chua chay lan nao (con o anh bia, co the chua co the video) cung tinh la dang dung
    window.kState = (!started && !window.kPaused && (!v || (v.paused && !v.ended))) ? 'stuck' : 'ok';
    if (moved) { if (started) { done = true; if (v) v.pause(); KBridge.ended(key); } return; }
    if (document.querySelector('.ytp-error, ytm-player-error-message-renderer')) { done = true; KBridge.error(key, 0); return; }
    if (!v) return;
    var ad = !!document.querySelector('.ad-showing');
    v.muted = false; v.volume = window.kVol / 100;
    if (window.kPaused) { if (!v.paused) v.pause(); }
    else if (v.paused && !v.ended) { var p = v.play(); if (p) p.catch(function () { v.muted = true; v.play(); }); }
    if (ad) return;
    if (v.ended && started) { done = true; KBridge.ended(key); return; }
    if (!started && v.currentTime > 0) { started = true; KBridge.state(key, 'playing'); }
    if (started && (++n % 2) === 0) KBridge.pos(key, v.currentTime * 1000, v.duration * 1000);
  }, 500);
  return window.kState;
})();
"""

    private fun js(code: String) {
        if (active) web?.evaluateJavascript(code, null)
    }

    fun pause() {
        paused = true
        js("window.kPaused=true")
    }

    fun resume() {
        paused = false
        js("window.kPaused=false")
    }

    fun seek(sec: Long) = js("var v=document.querySelector('video');if(v)v.currentTime=$sec")

    fun setVolume(v: Int) {
        volume = v.coerceIn(0, 100)
        js("window.kVol=$volume")
    }

    fun show(on: Boolean) {
        if (active) web?.visibility = if (on) View.VISIBLE else View.GONE
    }

    fun destroy() {
        active = false
        web?.destroy()
        web = null
    }

    fun stop() {
        if (!active) return
        active = false
        web?.loadUrl("about:blank")
        web?.visibility = View.GONE
        web?.onPause()
    }
}

/** Cham that vao giua WebView (nhu nguoi dung bam nut Play tren anh bia). Goi tren luong giao dien. */
internal fun tapCenter(w: WebView) {
    val t = SystemClock.uptimeMillis()
    for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, w.width / 2f, w.height / 2f, 0)
        w.dispatchTouchEvent(e)
        e.recycle()
    }
}
