package vn.savify.karaoke

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Theo doi mang dung chung cho moi che do (Nhac, YouTube, STIVI, Karaoke).
 * - Biet MAT MANG HAN (khong con Wi-Fi/LAN) hay CO WI-FI NHUNG KHONG RA DUOC INTERNET (modem/cap quang hong).
 * - Chong nhay: chi bao mat mang khi mat that su (>= ~2.5 giay), tranh bao nham khi Wi-Fi chap chon.
 * - Biet khi mang tro lai (cung Wi-Fi hay da doi sang Wi-Fi khac) de app TU DONG tai lai.
 * Chi chay khi co it nhat 1 man hinh dang hien (attach/detach) nen khong ton pin luc app o nen.
 */
object NetWatch {
    enum class Kind { OK, NO_NETWORK, NO_INTERNET }

    interface Listener {
        /** Mat mang (hoac doi nguyen nhan trong khi van mat). */
        fun onDown(kind: Kind, title: String, detail: String)
        /** Mang da tro lai. changedNetwork = true neu la Wi-Fi/mang khac voi luc mat. downMs = thoi gian da mat. */
        fun onUp(changedNetwork: Boolean, downMs: Long)
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArrayList<Listener>()
    private var app: Context? = null
    private var cm: ConnectivityManager? = null
    private var registered = false
    private var attached = 0

    @Volatile var kind: Kind = Kind.OK
        private set
    var title: String = ""
        private set
    var detail: String = ""
        private set
    var downSince = 0L
        private set

    private var noNetSince = 0L
    private var failStreak = 0
    private var probing = false
    private var lastNetId = 0
    private var netIdAtLoss = 0
    private var lastTransport = "wifi"   // wifi | lan | other

    fun isUp(): Boolean = kind == Kind.OK

    fun init(ctx: Context) {
        if (registered) return
        val a = ctx.applicationContext
        app = a
        try {
            val mgr = a.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm = mgr
            mgr.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { kick() }
                override fun onLost(network: Network) { kick() }
                override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) { kick() }
            })
            registered = true
        } catch (e: Throwable) {
            // Khong dang ky duoc callback: van chay bang vong kiem tra dinh ky
            registered = true
        }
    }

    private fun kick() { main.post { if (attached > 0) check() } }

    fun addListener(l: Listener) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    /** Man hinh hien: bat vong kiem tra. Goi trong onStart. */
    fun attach() {
        attached++
        if (attached == 1) {
            failStreak = 0
            main.post(tick)
        }
    }

    /** Man hinh an: giam vong kiem tra. Goi trong onStop. */
    fun detach() {
        if (attached > 0) attached--
        if (attached == 0) main.removeCallbacks(tick)
    }

    /** Kiem tra ngay (nguoi dung bam F5). */
    fun recheckNow() {
        failStreak = 0
        main.post { check() }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (attached <= 0) return
            check()
            main.postDelayed(this, if (kind == Kind.OK) 6000L else 3000L)
        }
    }

    private fun transportOf(c: NetworkCapabilities?): String = when {
        c == null -> lastTransport
        c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "lan"
        c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        else -> "other"
    }

    private fun check() {
        val mgr = cm ?: return
        val now = SystemClock.elapsedRealtime()
        val n: Network? = try { mgr.activeNetwork } catch (e: Throwable) { null }
        val caps: NetworkCapabilities? = try { n?.let { mgr.getNetworkCapabilities(it) } } catch (e: Throwable) { null }
        if (n == null || caps == null) {
            if (noNetSince == 0L) noNetSince = now
            if (now - noNetSince >= 2500L) setState(Kind.NO_NETWORK, now)
            else main.postDelayed({ if (attached > 0) check() }, 900L)
            return
        }
        noNetSince = 0L
        lastNetId = n.hashCode()
        lastTransport = transportOf(caps)
        if (probing) return
        probing = true
        io.execute {
            val ok = probe(n)
            main.post {
                probing = false
                if (attached <= 0) return@post
                if (ok) {
                    failStreak = 0
                    setState(Kind.OK, SystemClock.elapsedRealtime())
                } else {
                    failStreak++
                    if (failStreak >= 2) setState(Kind.NO_INTERNET, SystemClock.elapsedRealtime())
                    else main.postDelayed({ if (attached > 0) check() }, 1500L)
                }
            }
        }
    }

    /** Thanh cong neu BAT KY may chu nao tra loi (tranh bao nham khi 1 may chu bi chan). */
    private fun probe(n: Network): Boolean {
        val urls = arrayOf(
            "https://www.gstatic.com/generate_204",
            "https://www.youtube.com/generate_204",
            "http://cp.cloudflare.com/generate_204"
        )
        for (u in urls) {
            var c: HttpURLConnection? = null
            try {
                c = n.openConnection(URL(u)) as HttpURLConnection
                c.connectTimeout = 3500
                c.readTimeout = 3500
                c.instanceFollowRedirects = false
                c.useCaches = false
                c.requestMethod = "GET"
                val code = c.responseCode
                if (code == 204 || code == 200) return true
            } catch (e: Throwable) {
            } finally {
                try { c?.disconnect() } catch (e: Throwable) { }
            }
        }
        return false
    }

    private fun reasonFor(k: Kind): Pair<String, String> {
        val lan = lastTransport == "lan"
        return when (k) {
            Kind.NO_NETWORK ->
                if (lan) Pair("MẤT KẾT NỐI MẠNG LAN",
                    "Dây mạng đã bị rút hoặc router/switch bị tắt. Cắm lại dây hoặc bật lại router.")
                else Pair("MẤT KẾT NỐI WI-FI",
                    "TV không còn nối với Wi-Fi nào. Có thể router/modem bị tắt hoặc mất điện, hoặc TV đang đổi sang Wi-Fi khác.")
            Kind.NO_INTERNET ->
                if (lan) Pair("CÓ MẠNG LAN NHƯNG KHÔNG RA ĐƯỢC INTERNET",
                    "Router vẫn sáng nhưng Internet đang bị đứt (cáp quang / nhà mạng). Chờ một lúc hoặc khởi động lại modem.")
                else Pair("CÓ WI-FI NHƯNG KHÔNG RA ĐƯỢC INTERNET",
                    "TV vẫn nối Wi-Fi nhưng Internet đang bị đứt (cáp quang / nhà mạng). Chờ một lúc hoặc khởi động lại modem.")
            else -> Pair("", "")
        }
    }

    private fun setState(k: Kind, now: Long) {
        if (k == kind) return
        val prev = kind
        kind = k
        if (k == Kind.OK) {
            val down = if (downSince > 0) now - downSince else 0L
            val changed = netIdAtLoss != 0 && lastNetId != 0 && netIdAtLoss != lastNetId
            downSince = 0L
            title = ""; detail = ""
            for (l in listeners) try { l.onUp(changed, down) } catch (e: Throwable) { }
        } else {
            if (prev == Kind.OK) {
                downSince = now
                netIdAtLoss = lastNetId
            }
            val r = reasonFor(k)
            title = r.first; detail = r.second
            for (l in listeners) try { l.onDown(k, title, detail) } catch (e: Throwable) { }
        }
    }
}
