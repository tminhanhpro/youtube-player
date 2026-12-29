package vn.savify.karaoke

import android.app.Activity
import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class CardTag(val hit: SearchHit, val index: Int)
private class QueueTag(val item: QueueItem)
private class PlTag(val fp: FavPlaylist)
private class HabitChip(val label: String, val strong: Boolean, val act: () -> Unit)

/**
 * Youtube Player - giao dien TV 3 cot: [QR + the loai] [tim kiem + luoi ket qua] [dang phat + hang doi].
 * Man hinh phat nho o goc phai, tu phong to toan man hinh sau 5 giay khong bam phim remote TV,
 * bam bat ky phim nao tren remote TV -> thu nho ngay. Lenh tu dien thoai KHONG lam thu nho.
 */
@Suppress("DEPRECATION")
class MainActivity : Activity(), IframeHost {

    private companion object {
        const val RED = 0xFFFF1744.toInt()
        const val CYAN = 0xFF29B6F6.toInt()
        const val PINK = 0xFFFF4D8D.toInt()
        const val GREEN = 0xFF2ECC71.toInt()
        const val REQ_VOICE = 77
        const val REQ_PICK_FILES = 78
        const val REQ_PICK_PLAY = 79
        const val REQ_PICK_TREE = 80
        const val QUEUE_W = 456
        const val DOCK = 68          // kich thuoc nut o 2 hang nut duoi khung DANG PHAT
        const val REQ_PICK_TAKEOUT = 81
        const val TEAL = 0xFF26C6DA.toInt()
        var resumeFav = false
    }


    // ---- giao dien sang / toi ----
    private var dark = true
    private var BG = 0
    private var PANEL = 0
    private var PANEL2 = 0
    private var BORDER = 0
    private var MUTED = 0
    private var TXT = 0
    private var TXT2 = 0
    private var BTN = 0
    private var BTN_BORDER = 0
    private var BTN2 = 0
    private var THUMB = 0
    private var FOCUS = 0
    private var FOCUS2 = 0
    private var FOCUS_CARD = 0
    private var RING = 0xFFFFD600.toInt()      // vong sang quanh nut dang chon bang remote
    private var FOCUS_FILL = 0

    private fun applyTheme() {
        if (dark) {
            BG = 0xFF08080C.toInt(); PANEL = 0xFF111119.toInt(); PANEL2 = 0xFF1A1A26.toInt()
            BORDER = 0xFF262634.toInt(); MUTED = 0xFF9A9AB0.toInt()
            TXT = Color.WHITE; TXT2 = 0xFFD6D6E2.toInt()
            BTN = 0xFF2A2A38.toInt(); BTN_BORDER = 0xFF44445A.toInt(); BTN2 = 0xFF26263A.toInt()
            THUMB = 0xFF1B1B26.toInt(); FOCUS = 0x22FFFFFF; FOCUS2 = 0x33FFFFFF; FOCUS_CARD = 0xFF1A2230.toInt()
            RING = 0xFFFFD600.toInt(); FOCUS_FILL = 0x55FFD600
        } else {
            BG = 0xFFF1F3F8.toInt(); PANEL = 0xFFFFFFFF.toInt(); PANEL2 = 0xFFE9ECF3.toInt()
            BORDER = 0xFFCDD2DF.toInt(); MUTED = 0xFF5B6074.toInt()
            TXT = 0xFF14141C.toInt(); TXT2 = 0xFF2B2E3D.toInt()
            BTN = 0xFFE3E6EE.toInt(); BTN_BORDER = 0xFFB9BFCF.toInt(); BTN2 = 0xFFD5D9E5.toInt()
            THUMB = 0xFFD9DCE6.toInt(); FOCUS = 0x22000000; FOCUS2 = 0x33000000; FOCUS_CARD = 0xFFDCEBFA.toInt()
            RING = 0xFFE65100.toInt(); FOCUS_FILL = 0x55FF9800
        }
    }

    /** Doi giao dien sang <-> toi: luu lai roi dung lai man hinh (video van phat vi nam trong service). */
    private fun toggleTheme() {
        Settings(this).darkUi = !dark
        resumeFav = favMode
        recreate()
    }

    /** Bam logo: thoat Yeu thich / danh sach phat / hop thoai; o trang ket qua thi ve Trang chu. */
    private fun goHome() {
        val c = core ?: return
        if (ytMode) { ytOpenTab("home"); return }
        listOf(dlDialog, localDlg, catDialog, playedDlg).forEach { try { if (it?.isShowing == true) it.dismiss() } catch (e: Exception) {} }
        val sv = c.controller.search.value
        val back = plReturn
        if (favMode) {
            leaveFavMode()
            if (favFromHome) {
                favFromHome = false
                showHome()
            } else {
                syncCatToQuery(sv.query)
                renderSearch(sv)
            }
        } else if (SearchService.isSubQuery(sv.query) && plReturnHome) {
            plReturnHome = false
            plReturn = null
            showHome()
        } else if (SearchService.isSubQuery(sv.query) && back != null) {
            plReturn = null
            tvSearch(back)
        } else if (!homeMode) {
            showHome()
        }
        if (cardViews.isNotEmpty() && !fullscreen && !homeMode) cardViews[0].post { cardViews[0].requestFocus() }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var core: Core? = null
    private var coreJobs = ArrayList<Job>()
    private var searchJob: Job? = null

    // ---- views ----
    private lateinit var root: FrameLayout
    private lateinit var netBanner: NetBanner
    private lateinit var dash: LinearLayout
    private lateinit var videoBox: FrameLayout
    private lateinit var surface: SurfaceView
    private lateinit var slot: View
    private lateinit var idle: TextView
    private lateinit var resTag: TextView
    private lateinit var nowBadge: TextView
    private lateinit var videoFsBtn: View
    private lateinit var react: ReactionView
    private lateinit var msgView: MessageView
    private lateinit var nextBar: FrameLayout
    private lateinit var nextTv: TextView
    private var nextAnim: android.animation.ValueAnimator? = null
    private var nextShownText = ""
    private lateinit var nextCard: LinearLayout       // thumbnail bai ke tiep (goc phai duoi) khi sap het bai
    private lateinit var nextCardImg: ImageView
    private lateinit var nextCardTitle: TextView
    private lateinit var nextCardLabel: TextView
    private var nextCardId = ""
    private lateinit var volBox: LinearLayout
    private lateinit var volText: TextView
    private lateinit var volBar: android.widget.ProgressBar
    private val volHide = Runnable { volBox.visibility = View.GONE }

    private lateinit var remoteDot: IconView
    private lateinit var remoteText: TextView
    private lateinit var wifiIcon: IconView
    private lateinit var wifiText: TextView
    private lateinit var clock: TextView
    private lateinit var portPill: TextView
    private lateinit var qrImg: ImageView
    private lateinit var qrCard: LinearLayout
    private lateinit var dlBadge: TextView
    private lateinit var repeatBtn: View
    private lateinit var nowFavBtn: View
    private lateinit var nowFavIcon: IconView
    private lateinit var repeatIcon: IconView
    private lateinit var volSlider: SliderView
    private var dlDialog: AlertDialog? = null
    private var dlProgBox: LinearLayout? = null
    private var dlLibBox: LinearLayout? = null
    private var dlScopeBox: LinearLayout? = null
    private var dlLibTitle: TextView? = null
    private var dlFoot: TextView? = null
    private var dlFilter = ""
    private var dlLastCount = -1
    private var localDlg: AlertDialog? = null
    private var localItems: List<LocalItem> = emptyList()
    private var localFilter = ""
    private var localListBox: LinearLayout? = null
    private var localChipBox: LinearLayout? = null
    private var localAddAll: TextView? = null
    private var localStatus: TextView? = null
    private var pendingPlayIds: List<String> = emptyList()
    private lateinit var catBtnView: View
    private var catDialog: AlertDialog? = null
    private val queueBtns = ArrayList<ArrayList<View>>()
    private var pendingQFocus: Pair<Int, Int>? = null
    private var gridCols = 3
    private var centerWpx = 0
    private var leftWpx = 0
    private var queueHidden = false
    private lateinit var queuePanel: View
    private lateinit var queueToggleBtn: FrameLayout
    private lateinit var queueToggleBtn2: FrameLayout      // ban sao o hang nut duoi khung DANG PHAT
    private var queueBtnActive: View? = null               // nut an/hien hang cho vua bam (giu con tro remote tren nut do)
    private lateinit var favBtn2: LinearLayout
    private lateinit var fsBtn: LinearLayout
    private lateinit var fsNum: TextView
    private lateinit var fsCap: TextView
    // Ban sao nut tu phong lon o hang nut tren cung (gan logo)
    private lateinit var fsBtnTop: LinearLayout
    private lateinit var fsNumTop: TextView
    private lateinit var fsCapTop: TextView
    private var playedDlg: AlertDialog? = null
    // Thanh nut nhanh: an, bam 1 phim tren remote la hien ngay canh vi tri con tro dang chon
    private lateinit var quickBar: FrameLayout
    private lateinit var qbHub: FrameLayout
    private lateinit var qbHubTv: TextView
    private val quickBarBtns = ArrayList<View>()
    private val radialPos = ArrayList<FloatArray>() // toa do tam moi nut so voi tam vong (px)
    private var qbSize = 0
    private var quickBarPrev: View? = null
    private val quickBarHide = Runnable { hideQuickBar(true) }
    private var hotTryAt = 0L
    /** Sau khi bam nut an/hien hang cho: giu con tro remote tren nut do (khong cho nhay xuong luoi bai hat). */
    private var holdQueueFocusUntil = 0L
    private fun holdingQueueBtn() = SystemClock.elapsedRealtime() < holdQueueFocusUntil
    private var homeForYouOnly = false
    private lateinit var homeHead: LinearLayout
    private var homeHeadSig = ""
    private var homeHeadMix: View? = null
    private var homeHeadFy: View? = null
    private val homeChips = ArrayList<View>()          // chip "Tim nhanh" o dau trang (de remote di chuyen len/xuong chinh xac)
    private var homeRelLabel: TextView? = null
    private var homeMoreBtn: View? = null
    private lateinit var gridScroll: ScrollView
    /** MOT nguon "Goi y cho ban" dung chung cho trang chu, trang Goi y, bang tim kiem va nut Goi y (tai san de mo la co ngay). */
    private var forYouPager: HomeFeed.ForYouPager? = null
    private var homePager: HomeFeed.ForYouPager? = null
    private var homeRelBox: LinearLayout? = null
    private var homeMore: (() -> Unit)? = null
    private lateinit var qrCap: TextView
    private lateinit var qrUrl: TextView
    private lateinit var catBox: LinearLayout
    private lateinit var qualText: TextView
    private lateinit var searchEt: EditText
    private lateinit var searchField: LinearLayout
    private lateinit var editBox: LinearLayout
    private val barFocus = ArrayList<View>()   // cac nut tren thanh tim kiem (de nhay ve "Danh Muc" khi bam LEN tu ket qua)
    private val karaokeBtns = ArrayList<Pair<FrameLayout, Int>>()   // nut Karaoke (hang nut, vong CH+/CH-): (nut, ban kinh bo goc)
    private var karaokeOn = false
    private lateinit var centerView: View
    private lateinit var centerCol: LinearLayout
    private lateinit var rightView: View
    private lateinit var ytBodyView: View
    private lateinit var modeBtnView: View
    private lateinit var modeLbl: TextView
    private lateinit var status: TextView
    private lateinit var blackout: View
    private lateinit var qrDot: View
    private var lastConnShown: Boolean? = null
    // thanh loc (goi y that cua YouTube + "Cung ca si")
    private lateinit var filterScroll: android.widget.HorizontalScrollView
    private lateinit var filterRow: LinearLayout
    private lateinit var singerChip: TextView
    private var filterKey = ""
    private var filterJob: Job? = null
    private var singerHit: SearchHit? = null
    private var lastCardHit: SearchHit? = null
    private var focusFirstCard = false
    private lateinit var gridBox: LinearLayout
    private lateinit var titleTv: TextView
    private lateinit var subTv: TextView
    private lateinit var timeL: TextView
    private lateinit var timeR: TextView
    private lateinit var bar: SliderView
    private lateinit var playIcon: IconView
    private lateinit var queueBox: LinearLayout
    private lateinit var queueCount: TextView
    private lateinit var queueTotal: TextView

    // ---- state ----
    private var sc = 1f
    private var cardW = 0
    private var web: WebView? = null
    private var webFailed = false
    private var pageReady = false
    /** Tu khoa tim kiem truoc khi mo mot playlist (bam BACK de quay lai). */
    private var plReturn: String? = null
    private var pendingJs: String? = null
    private var surfaceAttached = false
    private var inSession = false
    private var vw = 0
    private var vh = 0
    private var par = 1f
    private var lastUi: UiState = UiState()
    private var lastQrUrl: String? = null

    private var fullscreen = false
    private var lastControlAt = 0L
    private var savedFocus: View? = null
    private var dialogs = 0

    private val cats = ArrayList<Cat>()
    private val favs = ArrayList<SearchHit>()
    private val favChannels = ArrayList<FavChannel>()
    private var favMode = false
    private var favFromHome = false
    private var homeMode = false
    private var homeSearchQuery = ""
    private var homeToken = 0
    private var plReturnHome = false
    private var homeJob: Job? = null
    private lateinit var suggestBox: LinearLayout
    private lateinit var suggestScroll: ScrollView
    private var suggestJob: Job? = null
    private var suggestVisible = false
    private var suggestSeq = 0
    private var suppressTextWatch = false
    private lateinit var favFooter: View
    private lateinit var backupInfoTv: TextView
    private val favPls = ArrayList<FavPlaylist>()
    private var favTab = 0 // 0 = Danh Sach Phat, 1 = Video, 2 = Kenh
    private var favSearchQuery = ""
    private lateinit var favBtn: LinearLayout
    private lateinit var countdownTv: TextView
    private var voiceWasPlaying = false
    private var selCat = 0
    private var startedSearch = false

    private val cardViews = ArrayList<View>()
    private var shownQuery = ""
    private var shownCount = 0
    private var shownFirst: String? = null
    private var lastQueueSig = ""

    private fun p(v: Int): Int = (v * sc).toInt()
    private fun TextView.sz(v: Int) = setTextSize(TypedValue.COMPLEX_UNIT_PX, v * sc)

    private val videoListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            vw = videoSize.width
            vh = videoSize.height
            par = if (videoSize.pixelWidthHeightRatio > 0) videoSize.pixelWidthHeightRatio else 1f
            resTag.text = if (vh > 0) "${vh}p" else ""
            fitSurface()
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = Settings(this).darkUi
        setTheme(if (dark) R.style.AppTheme else R.style.AppThemeLight)
        applyTheme()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lastControlAt = SystemClock.elapsedRealtime()
        buildUi()
        setContentView(root)
        hideSystemBars()
        netBanner = NetBanner(this) { auto -> netRefresh(auto) }
        // Man hinh khoi dong: wallpaper SPlayer phu kin ~1.8s roi mo dan
        val splash = ImageView(this)
        splash.scaleType = ImageView.ScaleType.CENTER_CROP
        splash.setImageResource(R.drawable.sk_wallpaper)
        addContentView(splash, android.view.ViewGroup.LayoutParams(-1, -1))
        splash.postDelayed({
            splash.animate().alpha(0f).setDuration(500).withEndAction { (splash.parent as? android.view.ViewGroup)?.removeView(splash) }.start()
        }, 1800)
        Updater.cleanup(this)
        Updater.resetSkip(this)   // "Bo qua" chi co hieu luc trong lan mo app do; mo lai app la thong bao lai
        root.postDelayed(object : Runnable {   // kiem tra ban moi luc mo app (sau 8 giay), roi lap lai moi 10 phut
            override fun run() {
                checkUpdate(false)
                root.postDelayed(this, 10 * 60 * 1000L)
            }
        }, 8000)
        root.viewTreeObserver.addOnGlobalFocusChangeListener { old, new ->
            pop(old, false)
            pop(new, true)
            // Con tro roi khoi thanh nut nhanh (do app tu ve lai man hinh...) thi tu dong an thanh
            if (quickBarOpen() && new != null && new !== qbHub && !quickBarBtns.contains(new)) hideQuickBar(false)
        }

        CrashLog.read(this)?.let { CrashLog.showScreen(this) }

        try {
            val i = Intent(this, KaraokeService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        } catch (e: Throwable) {
            CrashLog.write(this, "START_SERVICE", e)
            CrashLog.read(this)?.let { CrashLog.showScreen(this) }
        }
        scope.launch {
            delay(5000)
            if (core == null) CrashLog.read(this@MainActivity)?.let { CrashLog.showScreen(this@MainActivity) }
        }
        scope.launch {
            AppRuntime.core.collect { c ->
                detachCore()
                if (c != null) attachCore(c)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::netBanner.isInitialized) netBanner.start()
        core?.let {
            attachSurface(it)
            it.controller.attachIframeHost(this)
            it.controller.tvForeground()
        }
    }

    override fun onStop() {
        if (::netBanner.isInitialized) netBanner.stop()
        core?.let {
            it.controller.tvBackground()
            it.controller.attachIframeHost(null)
            detachSurface(it)
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        // Ve tu STIVI: neu chon MUSIC hoac YOUTUBE trong menu cua STivi thi doi giao dien cho khop
        try {
            val wantYt = Settings(this).uiMode == "yt"
            if (wantYt != ytMode) applyUiMode(wantYt, false)
        } catch (e: Throwable) { }
        web?.onResume()
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        nextAnim?.cancel()
        CloudSync.onApplied = null
        CloudSync.onCodeChanged = null
        CloudSync.detach()
        detachCore()
        scope.cancel()
        try {
            web?.destroy()
            watch?.destroy()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    // ------------------------------------------------------------------ attach / detach core

    private fun attachSurface(c: Core) {
        if (surfaceAttached) return
        c.controller.player.setVideoSurfaceView(surface)
        c.controller.player.addListener(videoListener)
        surfaceAttached = true
    }

    private fun detachSurface(c: Core) {
        if (!surfaceAttached) return
        c.controller.player.removeListener(videoListener)
        c.controller.player.clearVideoSurfaceView(surface)
        surfaceAttached = false
    }

    private fun attachCore(c: Core) {
        core = c
        PlayHistory.init(applicationContext)
        PlayLog.init(applicationContext)
        Blocked.init(c.settings.sp)
        CloudSync.onApplied = {
            runOnUiThread {
                afterFavsChanged()
                HomeFeed.clearCache(c.settings.sp)
            }
        }
        // TV khac doi ma khoi phuc -> TV nay tu chuyen theo: bao + cap nhat ma dang hien tren man hinh
        CloudSync.onCodeChanged = { nc ->
            runOnUiThread {
                toast("Mã khôi phục đã được đổi sang ${CloudSync.pretty(nc)}")
                syncDlgRef?.let { if (it.isShowing) { it.dismiss(); showSyncDialog() } }
            }
        }
        CloudSync.attach(c.settings.sp, scope)
        updateProfileBtn()
        Profiles.takePendingJoin()?.let { code ->
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try { CloudSync.startWith(code); "✔ Đã vào hồ sơ và đồng bộ" } catch (e: SyncException) { "⚠ " + (e.message ?: "Lỗi đồng bộ") } catch (e: Exception) { "⚠ Lỗi đồng bộ" }
                }
                refreshAfterProfile()
                toast(msg)
            }
        }
        attachSurface(c)
        c.controller.attachIframeHost(this)
        cats.clear()
        cats.addAll(Cats.load(c.settings.sp))
        favs.clear()
        favs.addAll(Favs.load(c.settings.sp))
        favChannels.clear()
        favChannels.addAll(FavChannels.load(c.settings.sp))
        loadPins()
        favPls.clear()
        favPls.addAll(FavPlaylists.load(c.settings.sp))
        // Backup ngoai (Tai xuong/YoutubePlayer-Backup): nap lai ban con thieu (sau khi cai lai app) + sao ban chua co ra ngoai
        scope.launch {
            withContext(Dispatchers.IO) {
                FavBackup.syncExternal(this@MainActivity)
                FavBackup.mirrorAll(this@MainActivity)
            }
            if (::backupInfoTv.isInitialized) updateBackupInfo()
        }
        if (gridCols != c.settings.gridCols) applyGridCols(c.settings.gridCols)
        refreshFsBtn()
        renderCats()
        if (resumeFav) { resumeFav = false; showFavorites() }
        coreJobs.add(scope.launch { delay(1500); warmForYou() })
        if (ytMode) {
            if (ytOld()) { if (ytTab == "home") ytTab = "favs"; if (::ytNavRow.isInitialized) ytBuildNav() }
            ytOpenTab(ytTab)
            // Old dang bat luc mo app -> phat ngau nhien ngay, toan man hinh (nhu vua bat Old)
            if (ytOld() && !OldAuto.done) {
                OldAuto.done = true
                root.postDelayed({ if (ytOld() && core != null) ytStartRandom() }, 250)
            }
        }
        coreJobs.add(scope.launch { c.controller.ui.collect { renderUi(it) } })
        coreJobs.add(scope.launch { c.controller.search.collect { renderSearch(it) } })
        coreJobs.add(scope.launch { c.controller.karaoke.collect { renderKaraokeBtn(it) } })
        coreJobs.add(scope.launch {
            c.controller.historyImported.collect { msg ->
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                resetForYou()
                if (homeMode && dialogs == 0) renderHome()
            }
        })
        coreJobs.add(scope.launch { c.controller.repeatMode.collect { renderRepeat(it) } })
        coreJobs.add(scope.launch { Downloads.changed.collect { onDownloadsChanged() } })
        coreJobs.add(scope.launch { c.controller.reactions.collect { react.fire(it) } })
        coreJobs.add(scope.launch { c.controller.messages.collect { msgView.show(it.first, it.second) } })
        coreJobs.add(scope.launch { c.controller.volumeEvents.collect { showVolume(it) } })
        coreJobs.add(scope.launch {
            c.controller.favsUpdated.collect {
                // Remote vua doi Yeu thich: nap lai tu bo nho TV
                favs.clear()
                favs.addAll(Favs.load(c.settings.sp))
                favPls.clear()
                favPls.addAll(FavPlaylists.load(c.settings.sp))
                if (favMode) {
                    renderFavs(curFavIdx())
                } else refreshHearts()
            }
        })
        coreJobs.add(scope.launch {
            c.controller.catsChanged.collect {
                // Remote vua doi danh muc: nap lai, giu nguyen the loai dang chon (neu con)
                val curQ = cats.getOrNull(selCat)?.q
                cats.clear()
                cats.addAll(Cats.load(c.settings.sp))
                selCat = if (curQ == null) -1 else cats.indexOfFirst { it.q == curQ }
                renderCats()
            }
        })
        coreJobs.add(scope.launch {
            while (true) {
                autoFullscreenCheck(c)
                delay(200)
            }
        })
        coreJobs.add(scope.launch {
            while (true) {
                tick(c)
                delay(1000)
            }
        })
        // Tu tim the loai dau tien de man hinh co noi dung ngay khi mo app
        if (!startedSearch && c.controller.search.value.query.isEmpty() && cats.isNotEmpty()) {
            startedSearch = true
            if (hasHomeContent(c)) showHome() else selectCat(0)
        }
    }

    private fun detachCore() {
        coreJobs.forEach { it.cancel() }
        coreJobs.clear()
        searchJob?.cancel()
        core?.let {
            try {
                detachSurface(it)
                it.controller.attachIframeHost(null)
            } catch (e: Exception) {
            }
        }
        core = null
    }

    // ------------------------------------------------------------------ UI helpers

    private fun lin(
        w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0
    ): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(w, h, weight)
        lp.setMargins(p(l), p(t), p(r), p(b))
        return lp
    }

    private fun box(fill: Int, radius: Int, strokeW: Int = 0, strokeC: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = p(radius).toFloat()
        if (strokeW > 0) g.setStroke(maxOf(1, p(strokeW)), strokeC)
        return g
    }

    private fun focusable(v: View, normal: Drawable, focused: Drawable) {
        if (focused is GradientDrawable) {
            // Nut dang chon: vien day + mau sang (de nhin tu xa tren TV)
            focused.setStroke(maxOf(p(7), 4), RING)
            val col = focused.getColor()?.defaultColor
            if (col != null && Color.alpha(col) < 0xC0) focused.setColor(FOCUS_FILL)
        }
        val sl = StateListDrawable()
        sl.addState(intArrayOf(android.R.attr.state_focused), focused)
        sl.addState(intArrayOf(), normal)
        v.background = sl
        v.isFocusable = true
        v.isFocusableInTouchMode = false
    }

    /** Nut vua nhan/mat focus: phong to nhe (chi scale, khong doi do cao/clip de khong anh huong cach ve man hinh). */
    private fun pop(v: View?, on: Boolean) {
        if (v == null || v is EditText || v === editBox || v.tag is CardTag || v.width <= 0) return // the bai hat nam sat mep khung cuon: phong to se bi cat vien
        val sc2 = if (on) 1f + (p(18).toFloat() / maxOf(v.width, v.height)).coerceIn(0.02f, 0.06f) else 1f
        v.animate().cancel()
        v.animate().scaleX(sc2).scaleY(sc2).setDuration(110).start()
    }

    private fun lbl(text: String, size: Int, color: Int = TXT, bold: Boolean = false, lines: Int = 0): TextView {
        val t = TextView(this)
        t.text = text
        t.sz(size)
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        if (lines > 0) {
            t.setSingleLine(lines == 1)
            t.maxLines = lines
            t.ellipsize = TextUtils.TruncateAt.END
        }
        return t
    }

    private fun spacer(): View = View(this)

    private fun mmss(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun toast(msg: String) {
        if (::blackout.isInitialized && blackout.visibility == View.VISIBLE) return // man hinh den tuyet doi: khong hien gi
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** So bai moi hang that su: an hang cho thi khung rong ra, them 1 bai moi hang (toi da 5). */
    private fun effCols(): Int = if (queueHidden) (gridCols.coerceIn(1, 4) + 1).coerceAtMost(5) else gridCols.coerceIn(1, 4)

    private fun calcCardW(): Int = calcCardWFor(effCols())

    private fun calcCardWFor(n: Int): Int = (centerWpx - p(14 * (n - 1)) - (if (n >= 3) 0 else p(8))) / n

    /**
     * So cot cua \"Goi y cho ban\": khi hang doi dang hien (khung giua hep) chi 2 cot de thumbnail TO nhu luc tim kiem,
     * khong bao gio 1 cot kieu danh sach nho; an hang doi thi toi da 3 cot.
     */
    private fun forYouCols(): Int = if (queueHidden) effCols().coerceIn(2, 3) else 2

    private fun track(b: AlertDialog.Builder): AlertDialog {
        val d = b.create()
        dialogs++
        d.setOnDismissListener { dialogs-- }
        // Mui ten trong hop thoai cung di thang theo hang / cot (xem spatialMove)
        d.setOnKeyListener { _, keyCode, ev ->
            ev.action == KeyEvent.ACTION_DOWN && isDpadKey(keyCode) && spatialMove(d.window?.decorView, d.currentFocus, keyCode)
        }
        d.show()
        d.listView?.let { lv ->
            lv.selector = box(FOCUS_FILL, 12, maxOf(p(5), 3), RING)
            lv.setDrawSelectorOnTop(true)
        }
        return d
    }

    // ------------------------------------------------------------------ UI construction

    private fun buildUi() {
        val dm = resources.displayMetrics
        sc = (dm.widthPixels / 1920f).coerceIn(0.4f, 2.5f)
        ytMode = Settings(this).uiMode == "yt"
        oldMode = Settings(this).ytOld
        val leftW = dm.widthPixels - p(64 + 520 + 16)
        leftWpx = leftW
        centerWpx = leftW - p(QUEUE_W + 16)
        cardW = calcCardW()

        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        dash = LinearLayout(this)
        dash.orientation = LinearLayout.VERTICAL
        // Nen: wallpaper SPlayer, phu lop mau nen (~88%) de giu chu de doc
        dash.background = wallDrawable((BG and 0x00FFFFFF) or 0xE0000000.toInt())
        dash.setPadding(p(32), p(16), p(32), p(24))
        root.addView(dash, FrameLayout.LayoutParams(-1, -1))
        buildQrCardOnce()
        dash.addView(buildTopBar(), lin(-1, p(102)))
        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL
        dash.addView(body, lin(-1, 0, 1f, t = 8))
        centerView = buildCenter()
        body.addView(centerView, lin(0, -1, 1f))
        // The hang doi nam ngang hang tren cung voi the DANG PHAT (khong con nam duoi hang nut Mix / Goi y)
        body.addView(queuePanel, lin(p(QUEUE_W), -1, l = 16))
        rightView = buildRight()
        body.addView(rightView, lin(p(520), -1, l = 16))
        ytBodyView = buildYtBody()
        body.addView(ytBodyView, lin(0, -1, 1f))
        ytBodyView.visibility = View.GONE

        buildVideoBox()
        buildQuickBar()

        react = ReactionView(this)
        root.addView(react, FrameLayout.LayoutParams(-1, -1))
        msgView = MessageView(this)
        root.addView(msgView, FrameLayout.LayoutParams(-1, -1))
        // Dai chu chay o dau man hinh: bao ten bai tiep theo khi gan het bai
        nextBar = FrameLayout(this)
        nextBar.setBackgroundColor(0xCC000000.toInt())
        nextBar.visibility = View.GONE
        nextBar.isFocusable = false
        nextTv = lbl("", 36, Color.WHITE, true, 1)
        nextTv.gravity = Gravity.CENTER_VERTICAL
        nextTv.isFocusable = false
        nextBar.addView(nextTv, FrameLayout.LayoutParams(-2, -1))
        root.addView(nextBar, FrameLayout.LayoutParams(-1, p(72), Gravity.TOP))

        // Thumbnail bai ke tiep o goc phai duoi (giong YouTube): hien cung luc voi dai chu chay khi con <= 20 giay
        nextCard = LinearLayout(this)
        nextCard.orientation = LinearLayout.VERTICAL
        nextCard.setPadding(p(8), p(8), p(8), p(10))
        nextCard.background = box(0x80000000.toInt(), 14, 0, 0)   // ban trong suot: noi tren hinh bai dang phat
        nextCard.elevation = p(12).toFloat()
        nextCard.isFocusable = false
        nextCard.visibility = View.GONE
        nextCardLabel = lbl("BÀI TIẾP THEO", 15, 0xFFFFF176.toInt(), true, 1)
        nextCardLabel.isFocusable = false
        nextCard.addView(nextCardLabel, LinearLayout.LayoutParams(-1, -2))
        nextCardImg = ImageView(this)
        nextCardImg.scaleType = ImageView.ScaleType.CENTER_CROP
        nextCardImg.setBackgroundColor(0xFF202020.toInt())
        nextCardImg.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, p(10).toFloat()) }
        }
        nextCardImg.clipToOutline = true
        val ncw = p(320)
        val nclp = LinearLayout.LayoutParams(ncw, ncw * 9 / 16)
        nclp.topMargin = p(6)
        nextCard.addView(nextCardImg, nclp)
        nextCardTitle = lbl("", 18, Color.WHITE, true, 2)
        nextCardTitle.isFocusable = false
        val ntlp = LinearLayout.LayoutParams(ncw, -2)
        ntlp.topMargin = p(6)
        nextCard.addView(nextCardTitle, ntlp)
        val ncl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
        ncl.rightMargin = p(28)
        ncl.bottomMargin = p(28)
        root.addView(nextCard, ncl)

        volBox = LinearLayout(this)
        volBox.orientation = LinearLayout.VERTICAL
        volBox.gravity = Gravity.CENTER_HORIZONTAL
        volBox.background = box(0xB3000000.toInt(), 16)
        volBox.setPadding(p(32), p(16), p(32), p(20))
        volText = lbl("", 28, Color.WHITE, true)
        volBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        volBar.max = 100
        volBar.progressTintList = android.content.res.ColorStateList.valueOf(RED)
        volBar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x66FFFFFF)
        volBox.addView(volText, LinearLayout.LayoutParams(-2, -2))
        volBox.addView(volBar, lin(p(360), p(10), t = 10))
        volBox.visibility = View.GONE
        val vlp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        vlp.bottomMargin = (dm.heightPixels * 0.15f).toInt()
        root.addView(volBox, vlp)

        // "Tat man hinh": lop den tuyet doi che toan bo giao dien (TV van mo, nhac van phat). Phim remote bat ky -> hien lai.
        blackout = View(this)
        blackout.setBackgroundColor(Color.BLACK)
        blackout.visibility = View.GONE
        blackout.isClickable = true
        blackout.setOnClickListener { blackoutOff() }
        root.addView(blackout, FrameLayout.LayoutParams(-1, -1))

        videoBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitSurface() }
        slot.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyVideoBox() }
        ytSlot.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyVideoBox() }
        applyUiMode(ytMode, true)
        root.viewTreeObserver.addOnGlobalFocusChangeListener { _, n ->
            val qb: View = queueBtnActive ?: queueToggleBtn
            if (n != null && holdingQueueBtn() && n !== qb && isInResultArea(n)) {
                // vua bam an/hien hang cho: neu focus bi day xuong luoi bai hat thi tra lai nut
                qb.post { qb.requestFocus() }
            } else onFocusMoved(n)
        }
    }


    private fun circleBtn(icon: String, bg: Int, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(bg, 28), box(bg, 28, 4, CYAN))
        f.addView(IconView(this, icon, Color.WHITE), FrameLayout.LayoutParams(p(28), p(28), Gravity.CENTER))
        f.setOnClickListener { onClick() }
        return f
    }

    private fun squareBtn(icon: String, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(PANEL, 18, 2, BORDER), box(FOCUS, 18, 3, CYAN))
        f.addView(IconView(this, icon, TXT), FrameLayout.LayoutParams(p(28), p(28), Gravity.CENTER))
        f.setOnClickListener { onClick() }
        return f
    }

    private val wallBmp: Bitmap by lazy {
        val o = android.graphics.BitmapFactory.Options()
        o.inSampleSize = 2
        android.graphics.BitmapFactory.decodeResource(resources, R.drawable.sk_wallpaper, o)
    }

    /** Nen wallpaper + lop phu mau [scrim] (co alpha). */
    private fun wallDrawable(scrim: Int): android.graphics.drawable.Drawable {
        val bd = android.graphics.drawable.BitmapDrawable(resources, wallBmp)
        bd.gravity = Gravity.FILL
        return android.graphics.drawable.LayerDrawable(arrayOf(bd, android.graphics.drawable.ColorDrawable(scrim)))
    }

    /** Logo SPlayer dung dau hop thoai. */
    private fun logoView(heightPx: Int): ImageView {
        val v = ImageView(this)
        v.setImageResource(R.drawable.logo_mark)
        v.adjustViewBounds = true
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.layoutParams = LinearLayout.LayoutParams(-2, heightPx)
        return v
    }

    private fun buildTopBar(): View {
        Profiles.init(this)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.TOP

        // Thu nho anh nhieu buoc (chia doi dan) de vien min, khong bi rang cua nhu khi thu nho 1 lan
        val logo = ImageView(this)
        val raw = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.logo_mark)
        // Logo cao ~76 (man 1920x1080), rong ~109; chu SPLAYER rong 245, cao ~41, cach logo ~11
        val lh = p(76)
        val lw = lh * raw.width / raw.height
        var cur = raw
        while (cur.width / 2 >= lw && cur.height / 2 >= lh) {
            cur = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
        }
        logo.setImageBitmap(Bitmap.createScaledBitmap(cur, lw, lh, true))
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        focusable(logo, box(Color.TRANSPARENT, 16), box(FOCUS, 16, 3, CYAN))
        logo.contentDescription = "Trang tìm kiếm"
        logo.setOnClickListener { goHome() }
        // Logo + tieu de, canh giua theo hang mic / tim kiem / che do (cung hang voi nut wifi)
        val lt = LinearLayout(this)
        lt.orientation = LinearLayout.HORIZONTAL
        lt.gravity = Gravity.CENTER_VERTICAL
        lt.addView(logo, lin(lw, lh))
        val titleCol = LinearLayout(this)
        titleCol.orientation = LinearLayout.VERTICAL
        val nameImg = ImageView(this)
        nameImg.setImageResource(R.drawable.name_mark)
        nameImg.adjustViewBounds = true
        nameImg.setPadding(0, 0, 0, 0)
        nameImg.scaleType = ImageView.ScaleType.FIT_CENTER
        nameImg.contentDescription = "SPLAYER"
        titleCol.addView(nameImg, lin(p(245), -2))
        lt.addView(titleCol, lin(-2, -2, l = 11))
        row.addView(lt, lin(-2, p(76)))

        // Thanh tim kiem nam tren cung (tu chu YOUTUBE PLAYER toi o mang/wifi); dong ket qua nam ngay duoi thanh tim kiem.
        // Cac nut QR / Cai dat / Giao dien sang-toi da chuyen xuong hang nut duoi cung cua khung DANG PHAT.
        val searchCol = LinearLayout(this)
        searchCol.orientation = LinearLayout.VERTICAL
        searchCol.addView(buildSearchBar(), lin(-1, p(68)))
        status = lbl("", 18, MUTED, false, 1)
        status.gravity = Gravity.CENTER_VERTICAL
        searchCol.addView(status, lin(-1, p(28), l = 22, t = 2))
        row.addView(searchCol, lin(0, -2, 1f, l = 18, r = 18))

        val chip = LinearLayout(this)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.background = box(PANEL, 28, 2, BORDER)
        chip.setPadding(p(14), p(8), p(14), p(8))
        wifiIcon = IconView(this, "wifi", TXT)
        chip.addView(wifiIcon, lin(p(26), p(26)))
        wifiText = lbl("", 20, TXT)
        chip.addView(wifiText, lin(-2, -2, l = 8))
        row.addView(chip, lin(-2, p(56), t = 6, r = 12))
        row.addView(buildProfileButton(), lin(-2, p(56), t = 6, r = 20))   // nut Profile nam ngay ben phai nut wifi

        clock = lbl("", 30, TXT, true)
        clock.gravity = Gravity.CENTER_VERTICAL
        row.addView(clock, lin(-2, p(68)))
        return row
    }



    /** The QR card (shown in a dialog from the QR button in the header). Views are updated by updateQr() every second. */
    private fun buildQrCard(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(lbl("QUÉT KẾT NỐI REMOTE", 24, TXT, true), lin(0, -2, 1f))
        portPill = lbl("", 16, GREEN, true)
        portPill.background = box(0x222ECC71, 20, 2, GREEN)
        portPill.setPadding(p(10), p(6), p(10), p(6))
        head.addView(portPill, lin(-2, -2))
        card.addView(head, lin(-1, -2))
        val st = LinearLayout(this)
        st.orientation = LinearLayout.HORIZONTAL
        st.gravity = Gravity.CENTER
        remoteDot = IconView(this, "dot", 0xFF666677.toInt())
        st.addView(remoteDot, lin(p(26), p(26), r = 6))
        remoteText = lbl("Chờ điện thoại kết nối", 22, MUTED, true, 1)
        st.addView(remoteText, lin(-2, -2))
        card.addView(st, lin(-1, -2, t = 12))
        qrImg = ImageView(this)
        qrImg.scaleType = ImageView.ScaleType.FIT_XY
        qrImg.background = box(Color.WHITE, 16)
        val qlp = lin(p(300), p(300), t = 16)
        qlp.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(qrImg, qlp)
        qrCap = lbl("Mở camera quét để điều khiển", 20, TXT, true, 1)
        qrCap.gravity = Gravity.CENTER
        card.addView(qrCap, lin(-1, -2, t = 14))
        qrUrl = lbl("", 17, MUTED, false, 1)
        qrUrl.gravity = Gravity.CENTER
        card.addView(qrUrl, lin(-1, -2, t = 2))
        return card
    }






    /** Hang nut ngay duoi thanh tim kiem, luon hien o moi trang: Trang chu, Mix, Goi y, Yeu thich, An/hien hang cho, Tat man hinh. (Nhac trong may, Tai ve, QR, Cai dat, Giao dien nam o hang nut duoi cung khung DANG PHAT.) */
    private fun buildQuickRow(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        favBtn = LinearLayout(this)
        favBtn.orientation = LinearLayout.HORIZONTAL
        favBtn.gravity = Gravity.CENTER
        favBtn.addView(IconView(this, "heart", Color.WHITE), lin(p(28), p(28)))
        favBtn.setOnClickListener { showFavorites() }
        updateFavBtn()
        val homeBtn = FrameLayout(this)
        focusable(homeBtn, box(0xFF5E35B1.toInt(), 28), box(0xFF5E35B1.toInt(), 28, 4, CYAN))
        val homeTv = lbl("🏠", 28, Color.WHITE, true)
        homeTv.gravity = Gravity.CENTER
        homeBtn.addView(homeTv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        homeBtn.contentDescription = "Trang chủ"
        homeBtn.setOnClickListener { showHome() }
        row.addView(homeBtn, lin(p(56), p(56)))
        val mixBtn = LinearLayout(this)
        mixBtn.orientation = LinearLayout.HORIZONTAL
        mixBtn.gravity = Gravity.CENTER
        mixBtn.setPadding(p(16), 0, p(16), 0)
        focusable(mixBtn, box(0xFF5E35B1.toInt(), 28), box(0xFF5E35B1.toInt(), 28, 4, CYAN))
        mixBtn.addView(lbl("🔀  Mix", 22, Color.WHITE, true, 1), lin(-2, -2))
        mixBtn.contentDescription = "Mix của tôi: phát ngẫu nhiên các bài hay nghe"
        mixBtn.setOnClickListener { playMyMix() }
        row.addView(mixBtn, lin(-2, p(56), l = 8))
        val diceBtn = FrameLayout(this)
        focusable(diceBtn, box(0xFF00897B.toInt(), 28), box(0xFF00897B.toInt(), 28, 4, CYAN))
        diceBtn.addView(IconView(this, "dice", Color.WHITE), FrameLayout.LayoutParams(p(36), p(36), Gravity.CENTER))
        diceBtn.contentDescription = "Phát ngẫu nhiên (không đưa vào hàng đợi)"
        diceBtn.setOnClickListener { startRandomPlay() }
        row.addView(diceBtn, lin(p(56), p(56), l = 8))
        val fyBtn = LinearLayout(this)
        fyBtn.orientation = LinearLayout.HORIZONTAL
        fyBtn.gravity = Gravity.CENTER
        fyBtn.setPadding(p(16), 0, p(16), 0)
        focusable(fyBtn, box(0xFFC62828.toInt(), 28), box(0xFFC62828.toInt(), 28, 4, CYAN))
        fyBtn.addView(lbl("✨  Gợi ý", 22, Color.WHITE, true, 1), lin(-2, -2))
        fyBtn.contentDescription = "Gợi ý cho bạn: nhảy tới phần video gợi ý"
        fyBtn.setOnClickListener { openForYou() }
        row.addView(fyBtn, lin(-2, p(56), l = 8))
        row.addView(favBtn, lin(p(56), p(56), l = 8))
        queueToggleBtn = circleBtn("queue", 0xFF3949AB.toInt()) { toggleQueuePanel(queueToggleBtn) }
        queueBtnActive = queueToggleBtn
        queueToggleBtn.contentDescription = "Ẩn / hiện cửa sổ hàng chờ phát"
        row.addView(queueToggleBtn, lin(p(56), p(56), l = 8))
        // Ban sao nut "Bai da phat" va nut "So giay tu phong lon" (nam giua nut an/hien hang cho va nut tat man hinh)
        val histTop = FrameLayout(this)
        focusable(histTop, box(0xFF6D4C41.toInt(), 28), box(0xFF6D4C41.toInt(), 28, 4, CYAN))
        val histTv = lbl("🕘", 28, Color.WHITE, true)
        histTv.gravity = Gravity.CENTER
        histTop.addView(histTv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        histTop.contentDescription = "Bài đã phát"
        histTop.setOnClickListener { showPlayedLog() }
        row.addView(histTop, lin(p(56), p(56), l = 8))
        fsBtnTop = LinearLayout(this)
        fsBtnTop.orientation = LinearLayout.VERTICAL
        fsBtnTop.gravity = Gravity.CENTER
        focusable(fsBtnTop, box(0xFF00838F.toInt(), 28), box(0xFF00838F.toInt(), 28, 4, CYAN))
        fsNumTop = lbl("5", 24, Color.WHITE, true, 1)
        fsNumTop.gravity = Gravity.CENTER
        fsCapTop = lbl("giây", 11, Color.WHITE, false, 1)
        fsCapTop.gravity = Gravity.CENTER
        fsBtnTop.addView(fsNumTop, lin(-2, -2))
        fsBtnTop.addView(fsCapTop, lin(-2, -2))
        fsBtnTop.setOnClickListener { cycleFullscreenSec() }
        row.addView(fsBtnTop, lin(p(56), p(56), l = 8))
        refreshFsBtn()
        val offBtn = circleBtn("power", 0xFF455A64.toInt()) { blackoutOn() }
        offBtn.contentDescription = "Tắt màn hình (nhạc vẫn phát)"
        row.addView(offBtn, lin(p(56), p(56), l = 8))
        return row
    }

    /** Nut giua Tai xuong va Tat man hinh: an / hien cua so hang cho. An thi luoi ket qua them 1 bai moi hang. */
    private fun isInResultArea(v: View): Boolean {
        var p: android.view.ViewParent? = v.parent
        if (v === gridBox) return true
        while (p != null) {
            if (p === gridBox) return true
            p = p.parent
        }
        return false
    }

    private fun toggleQueuePanel(src: View? = null) {
        if (src != null) queueBtnActive = src
        val keepBtn: View = queueBtnActive ?: queueToggleBtn
        holdQueueFocusUntil = SystemClock.elapsedRealtime() + 1500L // dat truoc khi ve lai luoi de cac ham ve khong cuop focus
        queueHidden = !queueHidden
        queuePanel.visibility = if (queueHidden) View.GONE else View.VISIBLE
        centerWpx = if (queueHidden) leftWpx else leftWpx - p(QUEUE_W + 16)
        val qIcon = if (queueHidden) "queue_off" else "queue"
        (queueToggleBtn.getChildAt(0) as? IconView)?.set(qIcon)
        if (::queueToggleBtn2.isInitialized) (queueToggleBtn2.getChildAt(0) as? IconView)?.set(qIcon)
        toast(if (queueHidden) "Đã ẩn hàng chờ · mỗi hàng kết quả hiện ${effCols()} bài" else "Đã hiện hàng chờ")
        applyGridCols(gridCols)
        // giu con tro remote dung yen tren nut (khong nhay xuong cac bai hat ben duoi)
        holdQueueFocusUntil = SystemClock.elapsedRealtime() + 1500L
        keepBtn.requestFocus()
        for (d in longArrayOf(0L, 80L, 250L, 600L, 1100L)) {
            keepBtn.postDelayed({ if (holdingQueueBtn() && !keepBtn.hasFocus()) keepBtn.requestFocus() }, d)
        }
    }

    private fun blackoutOn() {
        hideSuggest()
        hideIme()
        blackout.visibility = View.VISIBLE
    }

    private fun blackoutOff() {
        blackout.visibility = View.GONE
        lastControlAt = SystemClock.elapsedRealtime()
    }

    private fun isBlackout(): Boolean = ::blackout.isInitialized && blackout.visibility == View.VISIBLE

    /** Thanh tim kiem (nam o thanh tren cung): micro | o nhap + XOA + TIM + Danh Muc | Karaoke. */
    private fun buildSearchBar(): LinearLayout {
        val barRow = LinearLayout(this)
        barRow.orientation = LinearLayout.HORIZONTAL
        barRow.gravity = Gravity.CENTER_VERTICAL

        val mic = FrameLayout(this)
        focusable(mic, box(RED, 34, 2, 0x55FFFFFF), box(RED, 34, 4, CYAN))
        val micIc = IconView(this, "mic", TXT)
        mic.addView(micIc, FrameLayout.LayoutParams(p(30), p(30), Gravity.CENTER))
        mic.setOnClickListener { startVoice() }
        barRow.addView(mic, lin(p(68), p(68)))
        barFocus.add(mic)

        searchField = LinearLayout(this)
        searchField.orientation = LinearLayout.HORIZONTAL
        searchField.gravity = Gravity.CENTER_VERTICAL
        searchField.background = box(PANEL2, 36, 3, RED)
        searchField.setPadding(p(22), 0, p(10), 0)
        editBox = LinearLayout(this)
        editBox.orientation = LinearLayout.HORIZONTAL
        editBox.gravity = Gravity.CENTER_VERTICAL
        editBox.addView(IconView(this, "search", TXT), lin(p(30), p(30)))
        searchEt = EditText(this)
        searchEt.background = null
        searchEt.setTextColor(TXT)
        searchEt.setHintTextColor(MUTED)
        searchEt.hint = "Tìm bài hát, ca sĩ hoặc dán link"
        searchEt.sz(26)
        searchEt.setSingleLine(true)
        searchEt.inputType = InputType.TYPE_CLASS_TEXT
        searchEt.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchEt.setPadding(p(8), 0, p(8), 0)
        searchEt.setOnEditorActionListener { _, actionId, ev ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE ||
                (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                doTvSearch(searchEt.text.toString())
                stopEditing(true)
                true
            } else false
        }
        searchEt.setOnClickListener { startEditing() }
        searchEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) {
                if (!suppressTextWatch && searchEt.hasFocus()) onSearchTyped(e?.toString() ?: "")
            }
        })
        searchEt.setOnFocusChangeListener { _, f ->
            if (!f) stopEditing(false) // di chuyen sang nut khac -> thoat che do go chu
            updateSearchRing()
        }
        editBox.addView(searchEt, lin(0, -1, 1f, l = 6))
        // Khi remote di chuyen toi day chi chon o tim kiem; bam OK them 1 lan nua moi hien ban phim
        editBox.isFocusable = true
        editBox.isFocusableInTouchMode = false
        editBox.background = null
        if (Build.VERSION.SDK_INT >= 26) {
            // Android 8+ tu ve khung chon hinh chu nhat quanh o chu: tat di, chi dung vong sang quanh ca hop tim kiem
            editBox.defaultFocusHighlightEnabled = false
            searchEt.defaultFocusHighlightEnabled = false
            searchField.defaultFocusHighlightEnabled = false
        }
        editBox.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        searchEt.isFocusable = false
        searchEt.isFocusableInTouchMode = false
        editBox.setOnClickListener { startEditing() }
        editBox.setOnFocusChangeListener { _, f ->
            updateSearchRing()
            // chi di chuyen toi o tim kiem (chua bam OK, chua co ban phim): bang chu de hien ngay de chon
            if (f && !suggestVisible && dialogs == 0 && !fullscreen && !holdingQueueBtn()) renderSuggest("", null, emptyList())
        }
        searchField.addView(editBox, lin(0, -1, 1f))
        barFocus.add(editBox)

        // Nut XOA (ben trai nut TIM): xoa het chu trong o tim kiem
        val clearBtn = lbl("XOÁ", 22, TXT, true)
        clearBtn.gravity = Gravity.CENTER
        clearBtn.setPadding(p(18), 0, p(18), 0)
        focusable(clearBtn, box(0x55FF1744, 26, 2, RED), box(RED, 26, 3, CYAN))
        clearBtn.setOnClickListener {
            searchEt.setText("")
            startEditing()
        }
        searchField.addView(clearBtn, lin(-2, p(52), l = 8))
        barFocus.add(clearBtn)

        // Nut TIM
        val goBtn = lbl("TÌM", 22, TXT, true)
        goBtn.gravity = Gravity.CENTER
        goBtn.setPadding(p(20), 0, p(20), 0)
        focusable(goBtn, box(BTN, 26, 2, BTN_BORDER), box(FOCUS2, 26, 3, CYAN))
        goBtn.setOnClickListener {
            doTvSearch(searchEt.text.toString())
            stopEditing(false)
        }
        searchField.addView(goBtn, lin(-2, p(52), l = 8))
        barFocus.add(goBtn)

        // Nut Danh Muc (mo danh sach the loai)
        val catBtn = LinearLayout(this)
        catBtn.orientation = LinearLayout.HORIZONTAL
        catBtn.gravity = Gravity.CENTER
        catBtn.setPadding(p(16), 0, p(12), 0)
        focusable(catBtn, box(RED, 26), box(RED, 26, 3, CYAN))
        catBtn.addView(IconView(this, "folder", TXT), lin(p(24), p(24)))
        catBtn.addView(lbl("Danh Mục", 22, TXT, true), lin(-2, -2, l = 8))
        catBtn.addView(IconView(this, "chevron", TXT), lin(p(22), p(22), l = 4))
        catBtnView = catBtn
        catBtn.setOnClickListener { showCatMenu() }
        searchField.addView(catBtn, lin(-2, p(52), l = 8))
        barFocus.add(catBtn)
        barRow.addView(searchField, lin(0, p(68), 1f, l = 14))

        // Nut OLD (chi o STUBE): che do cho nguoi lon tuoi - chu to, it chip, kenh ghim
        val oldBtn = LinearLayout(this)
        oldBtn.orientation = LinearLayout.HORIZONTAL
        oldBtn.gravity = Gravity.CENTER
        oldBtn.setPadding(p(22), 0, p(22), 0)
        oldBtnLbl = lbl("Old", 22, Color.WHITE, true, 1)
        oldBtn.addView(oldBtnLbl, lin(-2, -2))
        oldBtn.contentDescription = "Old: chế độ cho người lớn tuổi"
        oldBtn.setOnClickListener { setOld(!oldMode) }
        oldBtn.visibility = if (ytMode) View.VISIBLE else View.GONE
        oldBtnView = oldBtn
        skinOld()
        barRow.addView(oldBtn, lin(-2, p(68), l = 14))
        barFocus.add(oldBtn)

        // Nut CHE DO (MUSIC, KARAOKE | YOUTUBE): bam xo xuong ngay duoi nut giong nut Danh Muc
        val modeBtn = LinearLayout(this)
        modeBtn.orientation = LinearLayout.HORIZONTAL
        modeBtn.gravity = Gravity.CENTER
        modeBtn.setPadding(p(18), 0, p(14), 0)
        focusable(modeBtn, box(0xFF5E35B1.toInt(), 34), box(0xFF5E35B1.toInt(), 34, 3, CYAN))
        modeBtn.addView(IconView(this, "swap", Color.WHITE), lin(p(26), p(26)))
        modeLbl = lbl("Chế độ", 22, Color.WHITE, true, 1)
        modeBtn.addView(modeLbl, lin(-2, -2, l = 8))
        modeBtn.addView(IconView(this, "chevron", Color.WHITE), lin(p(22), p(22), l = 4))
        modeBtn.contentDescription = "Chế độ: Music Karaoke hoặc STUBE"
        modeBtn.setOnClickListener { showModeMenu() }
        modeBtnView = modeBtn
        barRow.addView(modeBtn, lin(-2, p(68), l = 14))
        barFocus.add(modeBtn)
        return barRow
    }

    private fun buildCenter(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        catBox = LinearLayout(this)
        catBox.orientation = LinearLayout.VERTICAL

        // Bang goi y nam trong khung CUON (cao toi da ~60% man hinh): remote bam ↓ xuong cac dong goi y o duoi van chon duoc,
        // khung tu cuon theo dong dang chon (truoc day dong nao tran khoi man hinh la khong toi duoc)
        val maxSuggestH = (resources.displayMetrics.heightPixels * 0.6f).toInt()
        suggestScroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val avail = View.MeasureSpec.getSize(heightMeasureSpec)
                val cap = if (View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED || avail <= 0) maxSuggestH else minOf(maxSuggestH, avail)
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST))
            }
        }
        suggestScroll.isVerticalScrollBarEnabled = false
        suggestScroll.isFocusable = false
        suggestScroll.visibility = View.GONE
        suggestBox = object : LinearLayout(this) {
            override fun setVisibility(visibility: Int) {
                super.setVisibility(visibility)
                if (this@MainActivity::suggestScroll.isInitialized) suggestScroll.visibility = visibility
                if (visibility == View.VISIBLE) post { ytPositionSuggest() }
            }
        }
        suggestBox.orientation = LinearLayout.VERTICAL
        suggestBox.visibility = View.GONE
        suggestScroll.addView(suggestBox, FrameLayout.LayoutParams(-1, -2))
        col.addView(suggestScroll, lin(-1, -2, t = 8))
        col.addView(buildQuickRow(), lin(-1, p(60), t = 10))

        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.HORIZONTAL
        col.addView(mid, lin(-1, 0, 1f, t = 8))

        val gcol = LinearLayout(this)
        gcol.orientation = LinearLayout.VERTICAL
        // Dau trang co dinh (Trang chu + ket qua tim): Mix cua toi + hang Tim nhanh, remote bam ↑ la toi duoc
        homeHead = LinearLayout(this)
        homeHead.orientation = LinearLayout.VERTICAL
        gcol.addView(homeHead, lin(-1, -2))
        // Thanh loc: "Cung ca si" + goi y that cua YouTube cho cum dang tim (OK = thu hep ket qua, khong can go)
        filterScroll = android.widget.HorizontalScrollView(this)
        filterScroll.isHorizontalScrollBarEnabled = false
        filterScroll.visibility = View.GONE
        filterRow = LinearLayout(this)
        filterRow.orientation = LinearLayout.HORIZONTAL
        filterRow.gravity = Gravity.CENTER_VERTICAL
        filterScroll.addView(filterRow, FrameLayout.LayoutParams(-2, -1))
        singerChip = filterChip("🎤  Cùng ca sĩ", true) {
            singerHit?.let {
                focusFirstCard = true
                openChannel(it)
            }
        }
        singerChip.visibility = View.GONE
        filterRow.addView(singerChip, lin(-2, p(48), r = 10))
        gcol.addView(filterScroll, lin(-1, p(56), l = 4, t = 6, b = 6))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.clipToPadding = false
        gridBox = LinearLayout(this)
        gridBox.orientation = LinearLayout.VERTICAL
        gridBox.setPadding(p(4), p(6), p(4), p(20))
        sv.addView(gridBox, FrameLayout.LayoutParams(-1, -2))
        gridScroll = sv
        gcol.addView(sv, lin(-1, 0, 1f))
        // Chan trang Yeu thich: Backup | Khoi phuc (chi hien khi dang o trang Yeu thich)
        val ff = LinearLayout(this)
        ff.orientation = LinearLayout.VERTICAL
        backupInfoTv = lbl("", 18, MUTED, false, 1)
        ff.addView(backupInfoTv, lin(-1, -2, l = 8, b = 6))
        val ffRow = LinearLayout(this)
        ffRow.orientation = LinearLayout.HORIZONTAL
        fun ffBtn(text: String, act: () -> Unit): TextView {
            val b = lbl(text, 22, TXT, true, 1)
            b.gravity = Gravity.CENTER
            focusable(b, box(PANEL, 20, 2, BORDER), box(FOCUS_CARD, 20, 4, CYAN))
            b.setOnClickListener { act() }
            return b
        }
        ffRow.addView(ffBtn("🗂  Backup Center") { openBackupCenter() }, lin(0, p(60), 1f, r = 12))
        ffRow.addView(ffBtn("💾  Sao lưu") { doFavBackup() }, lin(0, p(60), 1f, r = 12))
        ffRow.addView(ffBtn("♻  Khôi phục") { doFavRestore() }, lin(0, p(60), 1f, r = 12))
        ff.addView(ffRow, lin(-1, -2))
        val ffRow2 = LinearLayout(this)
        ffRow2.orientation = LinearLayout.HORIZONTAL
        ffRow2.addView(ffBtn("🔗  Dán link playlist") { showFavPlaylistLink() }, lin(0, p(60), 1f))
        ff.addView(ffRow2, lin(-1, -2, t = 10))
        ff.visibility = View.GONE
        favFooter = ff
        gcol.addView(ff, lin(-1, -2, t = 6, b = 6))
        mid.addView(gcol, lin(0, -1, 1f))
        queuePanel = buildQueue()
        centerCol = col
        return col
    }

    private fun buildQueue(): View {
        val q = LinearLayout(this)
        q.orientation = LinearLayout.VERTICAL
        q.background = box(PANEL, 28, 2, BORDER)
        q.setPadding(p(18), p(16), p(18), p(14))
        val qh = LinearLayout(this)
        qh.orientation = LinearLayout.HORIZONTAL
        qh.gravity = Gravity.CENTER_VERTICAL
        qh.addView(lbl("HÀNG ĐỢI TIẾP THEO", 24, TXT, true), lin(0, -2, 1f))
        queueCount = lbl("0 bài", 18, TXT, true)
        queueCount.background = box(PANEL2, 18)
        queueCount.setPadding(p(14), p(4), p(14), p(4))
        qh.addView(queueCount, lin(-2, -2))
        q.addView(qh, lin(-1, -2))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        queueBox = LinearLayout(this)
        queueBox.orientation = LinearLayout.VERTICAL
        sv.addView(queueBox, FrameLayout.LayoutParams(-1, -2))
        q.addView(sv, lin(-1, 0, 1f, t = 10))
        val qf = LinearLayout(this)
        qf.orientation = LinearLayout.HORIZONTAL
        qf.gravity = Gravity.CENTER_VERTICAL
        queueTotal = lbl("", 14, MUTED, false, 1)
        qf.addView(queueTotal, lin(0, -2, 1f))
        val clearAll = lbl("Xoá hết", 22, RED, true)
        focusable(clearAll, box(Color.TRANSPARENT, 14), box(FOCUS, 14, 3, CYAN))
        clearAll.setPadding(p(14), p(6), p(14), p(6))
        clearAll.setOnClickListener { clearQueueAll() }
        qf.addView(clearAll, lin(-2, -2))
        val save = lbl("Lưu", 22, RED, true)
        focusable(save, box(Color.TRANSPARENT, 14), box(FOCUS, 14, 3, CYAN))
        save.setPadding(p(14), p(6), p(14), p(6))
        save.setOnClickListener { saveQueueAsPlaylist() }
        qf.addView(save, lin(-2, -2))
        val paste = lbl("Dán Link", 22, RED, true)
        focusable(paste, box(Color.TRANSPARENT, 14), box(FOCUS, 14, 3, CYAN))
        paste.setPadding(p(14), p(6), p(14), p(6))
        paste.setOnClickListener { showPasteLink() }
        qf.addView(paste, lin(-2, -2))
        q.addView(qf, lin(-1, -2, t = 8))
        return q
    }

    /** Nut "Xoá hết" ben trai nut Lưu: xoá toàn bộ hàng đợi tiếp theo (hỏi lại cho chắc). */
    private fun clearQueueAll() {
        val c = core ?: return
        val n = c.controller.queueItems().size
        if (n == 0) { toast("Hàng đợi đang trống"); return }
        confirmDanger(
            "XOÁ HẾT HÀNG ĐỢI?", "Hàng đợi tiếp theo · $n bài",
            "Bài đang phát vẫn giữ nguyên. Muốn giữ lại danh sách này thì bấm GIỮ LẠI rồi nhấn “Lưu”.", "XOÁ HẾT"
        ) {
            c.controller.clearQueue()
            toast("Đã xoá hết hàng đợi")
        }
    }

    private fun qBtn(icon: String, red: Boolean, qi: QueueItem, enabled: Boolean, onClick: () -> Unit): View {
        val b = FrameLayout(this)
        focusable(
            b,
            if (red) box(RED, 14) else box(PANEL2, 14, 2, BORDER),
            box(if (red) RED else BTN2, 14, 3, CYAN)
        )
        b.addView(IconView(this, icon, if (red) Color.WHITE else TXT), FrameLayout.LayoutParams(p(24), p(24), Gravity.CENTER))
        b.alpha = if (enabled) 1f else 0.35f
        b.tag = QueueTag(qi)
        b.setOnClickListener { if (enabled) onClick() }
        return b
    }






    private fun tbtn(icon: String, red: Boolean, onClick: () -> Unit): Pair<FrameLayout, IconView> {
        val b = FrameLayout(this)
        focusable(
            b,
            if (red) box(RED, 24) else box(PANEL2, 24, 2, BORDER),
            box(if (red) RED else BTN2, 24, 4, CYAN)
        )
        val ic = IconView(this, icon, if (red) Color.WHITE else TXT)
        b.addView(ic, FrameLayout.LayoutParams(p(30), p(30), Gravity.CENTER))
        b.setOnClickListener { onClick() }
        return Pair(b, ic)
    }

    private fun volBtn(up: Boolean): View {
        val vb = FrameLayout(this)
        vb.addView(IconView(this, if (up) "vup" else "vdown", TXT), FrameLayout.LayoutParams(p(28), p(28), Gravity.CENTER))
        focusable(vb, box(PANEL2, 20, 2, BORDER), box(FOCUS, 20, 3, CYAN))
        val d = if (up) 5 else -5
        vb.setOnClickListener { core?.controller?.changeVolume(d) }
        vb.setOnLongClickListener {
            val rep = object : Runnable {
                override fun run() {
                    if (!vb.isPressed) return
                    core?.controller?.changeVolume(d)
                    vb.postDelayed(this, 150)
                }
            }
            vb.postDelayed(rep, 150)
            true
        }
        return vb
    }

    private fun renderRepeat(m: Int) {
        if (!::repeatIcon.isInitialized) return
        repeatIcon.set(if (m == 1) "repeat1" else "repeat", if (m == 0) MUTED else RED)
        focusable(
            repeatBtn,
            if (m == 0) box(PANEL2, 24, 2, BORDER) else box(0x33FF1744, 24, 2, RED),
            box(BTN2, 24, 4, CYAN)
        )
    }

    private fun buildRight(): View {
        val now = LinearLayout(this)
        now.orientation = LinearLayout.VERTICAL
        now.background = box(PANEL, 28, 2, BORDER)
        now.setPadding(p(20), p(16), p(20), p(18))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(IconView(this, "dot", RED), lin(p(24), p(24)))
        head.addView(lbl("ĐANG PHÁT", 24, TXT, true), lin(-2, -2, l = 6))
        head.addView(spacer(), lin(0, 1, 1f))
        head.addView(IconView(this, "eq", RED), lin(p(26), p(26)))
        now.addView(head, lin(-1, -2))

        slot = View(this)
        // khung video thu nho theo chieu cao man hinh de 2 hang nut moi o duoi luon nam tron trong the
        val dmR = resources.displayMetrics
        val slotH = (dmR.heightPixels - p(798)).coerceIn(p(150), p(236))
        now.addView(slot, lin(-1, slotH, t = 10))

        titleTv = lbl("Chưa có bài hát", 30, TXT, true, 1)
        now.addView(titleTv, lin(-1, -2, t = 14))
        subTv = lbl("", 22, MUTED, false, 1)
        now.addView(subTv, lin(-1, -2, t = 2))

        val prog = LinearLayout(this)
        prog.orientation = LinearLayout.HORIZONTAL
        prog.gravity = Gravity.CENTER_VERTICAL
        timeL = lbl("00:00", 19, MUTED)
        timeR = lbl("00:00", 19, MUTED)
        // Thanh tua: chon duoc bang remote TV nhu thanh am luong (Trai/Phai = tua, giu phim = tua nhanh dan)
        bar = SliderView(this)
        bar.trackColor = BTN
        bar.knobColor = TXT
        focusable(bar, box(Color.TRANSPARENT, 16), box(FOCUS, 16, 3, CYAN))
        bar.setOnKeyListener { _, k, ev ->
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (ev.action == KeyEvent.ACTION_DOWN) nudgeSeek(if (k == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1, ev.repeatCount)
                else if (ev.action == KeyEvent.ACTION_UP) flushSeek()
                true
            } else false
        }
        bar.setOnTouchListener { v, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE || ev.action == MotionEvent.ACTION_UP) {
                val dur = core?.controller?.progress()?.get(1) ?: 0L
                if (dur > 0) seekPreview((ev.x / v.width.coerceAtLeast(1)).coerceIn(0f, 1f) * dur, ev.action == MotionEvent.ACTION_UP)
                true
            } else false
        }
        prog.addView(timeL, lin(-2, -2))
        prog.addView(bar, lin(0, p(48), 1f, l = 12, r = 12))
        prog.addView(timeR, lin(-2, -2))
        now.addView(prog, lin(-1, -2, t = 12))

        // Hang tren: lui 10s | phat/dung | bai tiep | tua 10s
        // Hang duoi: yeu thich bai dang phat | phat lai tu dau | lap lai
        val ctr = LinearLayout(this)
        ctr.orientation = LinearLayout.HORIZONTAL
        val b1 = tbtn("rew", false) { core?.controller?.seekTo(null, -10_000L) }
        val b2 = tbtn("pause", true) {
            val c = core ?: return@tbtn
            if (lastUi.state == PState.PAUSED) c.controller.resume() else c.controller.pause()
        }
        playIcon = b2.second
        val b3 = tbtn("next", false) { core?.controller?.skip() }
        val b4 = tbtn("ff", false) { core?.controller?.seekTo(null, 10_000L) }
        val bs = listOf(b1.first, b2.first, b3.first, b4.first)
        bs.forEachIndexed { i, v -> ctr.addView(v, lin(0, p(70), 1f, r = if (i < bs.size - 1) 8 else 0)) }
        now.addView(ctr, lin(-1, -2, t = 16))

        val ctr2 = LinearLayout(this)
        ctr2.orientation = LinearLayout.HORIZONTAL
        val bf = tbtn("heart", false) { toggleNowFav() }
        nowFavBtn = bf.first
        nowFavIcon = bf.second
        val b5 = tbtn("replay", false) {
            core?.controller?.restart()
            toast("Phát lại từ đầu")
        }
        val b6 = tbtn("repeat", false) {
            val m = core?.controller?.cycleRepeat() ?: 0
            toast(when (m) { 1 -> "Lặp lại: 1 BÀI"; 2 -> "Lặp lại: CẢ HÀNG ĐỢI"; else -> "Lặp lại: TẮT" })
        }
        repeatBtn = b6.first
        repeatIcon = b6.second
        val bs2 = listOf(bf.first, b5.first, b6.first)
        bs2.forEach { ctr2.addView(it, lin(0, p(70), 1f, r = 8)) }
        val bSim = lbl("🎯 Giống", 20, TXT, true, 1)
        bSim.gravity = Gravity.CENTER
        focusable(bSim, box(BTN, 20, 2, BTN_BORDER), box(FOCUS2, 20, 4, CYAN))
        bSim.contentDescription = "Bài giống bài này"
        bSim.setOnClickListener {
            val it0 = core?.controller?.currentItem()
            if (it0 == null) toast("Chưa có bài đang phát")
            else openRelated(SearchHit(it0.videoId, it0.title, it0.channel, it0.durationSec))
        }
        ctr2.addView(bSim, lin(0, p(70), 1f))
        now.addView(ctr2, lin(-1, -2, t = 12))
        renderRepeat(0)
        renderNowFav()

        // Am luong: [-] ---o--- [+]
        val vr = LinearLayout(this)
        vr.orientation = LinearLayout.HORIZONTAL
        vr.gravity = Gravity.CENTER_VERTICAL
        vr.addView(volBtn(false), lin(p(60), p(60)))
        volSlider = SliderView(this)
        volSlider.trackColor = BTN
        volSlider.knobColor = TXT
        focusable(volSlider, box(Color.TRANSPARENT, 16), box(FOCUS, 16, 3, CYAN))
        volSlider.setOnKeyListener { _, k, ev ->
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (ev.action == KeyEvent.ACTION_DOWN) core?.controller?.changeVolume(if (k == KeyEvent.KEYCODE_DPAD_RIGHT) 5 else -5)
                true
            } else false
        }
        volSlider.setOnTouchListener { v, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE) {
                core?.controller?.setVolumeAbs((ev.x / v.width.coerceAtLeast(1) * 100).toInt())
                true
            } else false
        }
        vr.addView(volSlider, lin(0, p(60), 1f, l = 12, r = 12))
        vr.addView(volBtn(true), lin(p(60), p(60)))
        now.addView(vr, lin(-1, -2, t = 16))

        // Hang nut 1 (ban sao hang nut duoi thanh tim kiem, to hon): Trang chu | Yeu thich | An/hien hang cho | So giay tu phong lon | Tat man hinh | Bai da phat
        now.addView(buildDockRowA(), lin(-1, p(DOCK), t = 14))
        // Hang nut 2 (dung duoi cung): Nhac trong may | Tai ve | QR ket noi | Cai dat | Giao dien sang-toi
        now.addView(buildDockRowB(), lin(-1, p(DOCK), t = 10))

        qualText = lbl("", 18, MUTED, false, 1)
        qualText.gravity = Gravity.CENTER
        now.addView(qualText, lin(-1, -2, t = 14))
        return now
    }


    // ------------------------------------------------------------------ 2 hang nut duoi cung khung DANG PHAT

    /** Dan deu cac nut vuong DOCK x DOCK tren 1 hang (khoang cach dong deu, hai dau sat mep). */
    private fun dockRow(views: List<View>): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v ->
            if (i > 0) r.addView(spacer(), lin(0, 1, 1f))
            r.addView(v, lin(p(DOCK), p(DOCK)))
        }
        return r
    }

    private fun dockCircle(icon: String, bg: Int, desc: String, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(bg, DOCK / 2), box(bg, DOCK / 2, 4, CYAN))
        f.addView(IconView(this, icon, Color.WHITE), FrameLayout.LayoutParams(p(36), p(36), Gravity.CENTER))
        f.contentDescription = desc
        f.setOnClickListener { onClick() }
        return f
    }

    private fun dockEmoji(emoji: String, bg: Int, desc: String, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(bg, DOCK / 2), box(bg, DOCK / 2, 4, CYAN))
        val tv = lbl(emoji, 34, Color.WHITE, true)
        tv.gravity = Gravity.CENTER
        f.addView(tv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        f.contentDescription = desc
        f.setOnClickListener { onClick() }
        return f
    }

    /** Nut tron mau nen + icon ve bang code (dung cho xuc xac: ro hon emoji tren TV). */
    private fun dockIconBg(icon: String, bg: Int, desc: String, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(bg, DOCK / 2), box(bg, DOCK / 2, 4, CYAN))
        f.addView(IconView(this, icon, Color.WHITE), FrameLayout.LayoutParams(p(40), p(40), Gravity.CENTER))
        f.contentDescription = desc
        f.setOnClickListener { onClick() }
        return f
    }

    private fun dockSquare(icon: String, desc: String, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        focusable(f, box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
        f.addView(IconView(this, icon, TXT), FrameLayout.LayoutParams(p(36), p(36), Gravity.CENTER))
        f.contentDescription = desc
        f.setOnClickListener { onClick() }
        return f
    }

    /** Hang tren: cung chuc nang voi hang nut duoi thanh tim kiem + nut chinh so giay tu phong lon + nut Bai da phat. */
    private fun buildDockRowA(): View {
        val home = dockEmoji("🏠", 0xFF5E35B1.toInt(), "Trang chủ") { showHome() }

        favBtn2 = LinearLayout(this)
        favBtn2.orientation = LinearLayout.HORIZONTAL
        favBtn2.gravity = Gravity.CENTER
        favBtn2.addView(IconView(this, "heart", Color.WHITE), lin(p(36), p(36)))
        favBtn2.contentDescription = "Yêu thích"
        favBtn2.setOnClickListener { showFavorites() }
        updateFavBtn()

        queueToggleBtn2 = dockCircle("queue", 0xFF3949AB.toInt(), "Ẩn / hiện cửa sổ hàng chờ phát") { toggleQueuePanel(queueToggleBtn2) }

        // Nut so giay tu phong lon: hien so giay thuc te ngay trong nut, bam la doi 3 -> 5 -> 10 -> 15 -> 30 -> 60 -> TAT
        fsBtn = LinearLayout(this)
        fsBtn.orientation = LinearLayout.VERTICAL
        fsBtn.gravity = Gravity.CENTER
        focusable(fsBtn, box(0xFF00838F.toInt(), DOCK / 2), box(0xFF00838F.toInt(), DOCK / 2, 4, CYAN))
        fsNum = lbl("5", 30, Color.WHITE, true, 1)
        fsNum.gravity = Gravity.CENTER
        fsCap = lbl("giây", 14, Color.WHITE, false, 1)
        fsCap.gravity = Gravity.CENTER
        fsBtn.addView(fsNum, lin(-2, -2))
        fsBtn.addView(fsCap, lin(-2, -2))
        fsBtn.setOnClickListener { cycleFullscreenSec() }
        refreshFsBtn()

        val power = dockCircle("power", 0xFF455A64.toInt(), "Tắt màn hình (nhạc vẫn phát)") { blackoutOn() }
        val hist = dockEmoji("🕘", 0xFF6D4C41.toInt(), "Bài đã phát") { showPlayedLog() }
        val rnd = dockIconBg("dice", 0xFF00897B.toInt(), "Phát ngẫu nhiên") { startRandomPlay() }
        return dockRow(listOf(home, rnd, favBtn2, queueToggleBtn2, fsBtn, power, hist))
    }

    /** Hang duoi cung: Nhac trong may | Tai ve | QR ket noi | Cai dat | Giao dien sang-toi. */
    private fun buildDockRowB(): View {
        val folder = dockCircle("folder", 0xFF2E7D32.toInt(), "Nhạc và video trong máy") { showLocal() }
        val dl = dockCircle("download", 0xFF00897B.toInt(), "Tải sẵn") { showDownloads() }
        dlBadge = lbl("0", 14, Color.WHITE, true)
        dlBadge.gravity = Gravity.CENTER
        dlBadge.background = box(RED, 11)
        dlBadge.visibility = View.GONE
        dl.addView(dlBadge, FrameLayout.LayoutParams(p(24), p(24), Gravity.TOP or Gravity.END))
        // Nut QR co cham tron: xanh = dien thoai da ket noi (chi tiet "Cho dien thoai ket noi" nam trong hop thoai QR)
        val qr = dockCircle("qr", 0xFF1565C0.toInt(), "Mã QR kết nối điện thoại") { showQr() }
        qrDot = View(this)
        qrDot.background = box(0xFF666677.toInt(), 8)
        val qdl = FrameLayout.LayoutParams(p(18), p(18), Gravity.TOP or Gravity.END)
        qdl.setMargins(0, p(7), p(7), 0)
        qr.addView(qrDot, qdl)
        val gear = dockCircle("gear", 0xFFEF6C00.toInt(), "Cài đặt") { showSettings() }
        val theme = dockCircle("contrast", 0xFF8E24AA.toInt(), "Đổi giao diện sáng / tối") { toggleTheme() }
        return dockRow(listOf(dockKaraoke(), folder, dl, qr, gear, theme))
    }

    /** So giay tu phong lon: MUSIC va YOUTUBE co gia tri rieng, doc lap nhau. */
    private fun fsSecOf(s: Settings): Int = if (ytMode) s.fullscreenSecYt else s.fullscreenSec
    private fun setFsSec(s: Settings, v: Int) { if (ytMode) s.fullscreenSecYt = v else s.fullscreenSec = v }

    /** Doi so giay tu phong lon video: 3 -> 5 -> 10 -> 15 -> 30 -> 60 -> TAT (dung chung voi Cai dat). */
    private fun cycleFullscreenSec(announce: Boolean = true) {
        val s = core?.settings ?: return
        val opts = intArrayOf(3, 5, 10, 15, 30, 60, 0)
        val cur = opts.indexOf(fsSecOf(s))
        setFsSec(s, opts[(cur + 1) % opts.size])
        lastControlAt = SystemClock.elapsedRealtime()
        refreshFsBtn()
        if (announce) toast(if (fsSecOf(s) == 0) "Tự phóng lớn video: TẮT" else "Tự phóng lớn video sau ${fsSecOf(s)} giây không bấm phím")
    }

    /** Ve lai so giay thuc te trong nut (TAT thi hien chu TAT). */
    private fun refreshFsBtn() {
        val sec = core?.settings?.let { fsSecOf(it) } ?: return
        if (::fsBtn.isInitialized) {
            if (sec == 0) {
                fsNum.text = "TẮT"
                fsNum.sz(22)
                fsCap.text = "phóng lớn"
                fsBtn.contentDescription = "Tự phóng lớn video: tắt. Bấm để đổi"
            } else {
                fsNum.text = sec.toString()
                fsNum.sz(30)
                fsCap.text = "giây"
                fsBtn.contentDescription = "Tự phóng lớn video sau $sec giây. Bấm để đổi"
            }
        }
        if (::fsBtnTop.isInitialized) {
            if (sec == 0) {
                fsNumTop.text = "TẮT"
                fsNumTop.sz(18)
                fsCapTop.text = "lớn"
                fsBtnTop.contentDescription = "Tự phóng lớn video: tắt. Bấm để đổi"
            } else {
                fsNumTop.text = sec.toString()
                fsNumTop.sz(24)
                fsCapTop.text = "giây"
                fsBtnTop.contentDescription = "Tự phóng lớn video sau $sec giây. Bấm để đổi"
            }
        }
    }

    // ------------------------------------------------------------------ Nhat ky bai da phat

    private fun agoText(ts: Long): String {
        if (ts <= 0L) return ""
        val m = (System.currentTimeMillis() - ts) / 60000L
        return when {
            m < 1 -> "vừa xong"
            m < 60 -> "$m phút trước"
            m < 1440 -> "${m / 60} giờ trước"
            m < 43200 -> "${m / 1440} ngày trước"
            else -> SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(ts))
        }
    }

    /** Nut 🕘: danh sach TAT CA bai da phat (moi nhat tren cung), loc theo ten, phat ngay hoac them vao hang doi. */
    private fun showPlayedLog() {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🕘  Bài đã phát", 32, TXT, true), lin(-1, -2))
        body.addView(lbl("Bài nào phát quá 5 giây đều được lưu ở đây · bài vừa nghe nằm trên cùng", 17, MUTED, false, 2), lin(-1, -2, t = 6))
        var flt = ""
        var dlg: AlertDialog? = null
        val st = lbl("", 17, MUTED, false, 1)
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        fun fill() {
            val all = PlayLog.all()
            val f = TextNorm.norm(flt)
            val list = if (f.isEmpty()) all else all.filter { TextNorm.norm(it.title).contains(f) || TextNorm.norm(it.channel).contains(f) }
            st.text = when {
                all.isEmpty() -> "Chưa có bài nào được phát."
                list.isEmpty() -> "Không có bài nào khớp."
                list.size > 150 -> "Hiển thị 150/${list.size} bài, gõ để lọc"
                else -> "${list.size} bài"
            }
            lb.removeAllViews()
            for (e in list.take(150)) {
                val item = e
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(p(8), p(6), p(8), p(6))
                r.addView(IconView(this, "note", PINK), lin(p(26), p(26)))
                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                info.addView(lbl(item.title, 22, TXT, true, 1), lin(-1, -2))
                val times = if (item.plays > 1) " · ${item.plays} lần" else ""
                info.addView(lbl("${item.channel} · ${agoText(item.last)}$times", 16, MUTED, false, 1), lin(-1, -2, t = 2))
                r.addView(info, lin(0, -2, 1f, l = 12))
                r.addView(iconBtn("play", true, Color.WHITE, "Phát ngay") {
                    playNowItem(item.videoId, item.title, item.channel, item.durationSec)
                    dlg?.dismiss()
                }, lin(p(56), p(46), l = 8))
                r.addView(iconBtn("queue_add", false, TXT, "Thêm vào hàng đợi") { addHit(item.toHit(), false) }, lin(p(56), p(46), l = 8))
                r.addView(heartIconBtn(item.toHit()), lin(p(56), p(46), l = 8))
                lb.addView(r, lin(-1, -2))
            }
        }
        body.addView(filterEdit("Lọc theo tên bài hoặc ca sĩ") { flt = it; fill() }, lin(-1, p(58), t = 10))
        body.addView(st, lin(-1, -2, l = 6, t = 6))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(lb, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(400), t = 4))
        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        fr.gravity = Gravity.END
        fr.addView(sheetBtn("XOÁ NHẬT KÝ", false) {
            confirmDanger("XOÁ NHẬT KÝ BÀI ĐÃ PHÁT?", "Danh sách bài đã phát", "Không ảnh hưởng Yêu thích, Nghe gần đây và danh sách phát đã lưu.", "XOÁ") {
                PlayLog.clear()
                fill()
                toast("Đã xoá nhật ký bài đã phát")
            }
        }, lin(p(260), p(60), r = 12))
        fr.addView(sheetBtn("ĐÓNG", false) { dlg?.dismiss() }, lin(p(150), p(60)))
        body.addView(fr, lin(-1, -2, t = 14))
        dlg = showSheet(body, 1060)
        playedDlg = dlg
        fill()
    }

    private fun buildVideoBox() {
        videoBox = FrameLayout(this)
        videoBox.setBackgroundColor(Color.BLACK)
        // Nen cho mac dinh (SPlayer): hien khi chua phat bai nao
        idleBg = ImageView(this)
        idleBg.scaleType = ImageView.ScaleType.CENTER_CROP
        idleBg.setImageResource(R.drawable.sk_wallpaper)
        idleBg.visibility = View.GONE
        videoBox.addView(idleBg, FrameLayout.LayoutParams(-1, -1))
        surface = SurfaceView(this)
        surface.visibility = View.INVISIBLE
        videoBox.addView(surface, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))

        idle = lbl("", 22, Color.WHITE, true)
        idle.gravity = Gravity.CENTER
        idle.setPadding(p(20), 0, p(20), p(10))
        idle.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        idle.visibility = View.GONE
        videoBox.addView(idle, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        resTag = lbl("", 16, Color.WHITE, true)
        resTag.background = box(0x99000000.toInt(), 8)
        resTag.setPadding(p(10), p(3), p(10), p(3))
        val rlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        rlp.setMargins(p(12), p(12), 0, 0)
        videoBox.addView(resTag, rlp)

        nowBadge = lbl("ĐANG PHÁT", 16, Color.WHITE, true)
        nowBadge.background = box(RED, 8)
        nowBadge.setPadding(p(10), p(3), p(10), p(3))
        val nlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        nlp.setMargins(0, p(12), p(12), 0)
        videoBox.addView(nowBadge, nlp)

        countdownTv = lbl("", 72, Color.WHITE, true)
        countdownTv.gravity = Gravity.CENTER
        countdownTv.background = box(0xAA000000.toInt(), 60, 4, 0xFFFF4D8D.toInt())
        countdownTv.visibility = View.GONE
        videoBox.addView(countdownTv, FrameLayout.LayoutParams(p(120), p(120), Gravity.CENTER))

        val fs = FrameLayout(this)
        focusable(fs, box(0x99000000.toInt(), 30, 2, 0x55FFFFFF), box(0xCC000000.toInt(), 30, 4, CYAN))
        fs.addView(IconView(this, "fullscreen", Color.WHITE), FrameLayout.LayoutParams(p(30), p(30), Gravity.CENTER))
        fs.setOnClickListener {
            lastControlAt = SystemClock.elapsedRealtime()
            enterFullscreen()
        }
        videoFsBtn = fs
        val flp = FrameLayout.LayoutParams(p(60), p(60), Gravity.BOTTOM or Gravity.END)
        flp.setMargins(0, 0, p(12), p(12))
        videoBox.addView(fs, flp)

        root.addView(videoBox, FrameLayout.LayoutParams(0, 0))

        // Bang goi y tim kiem cua che do YOUTUBE: NAM DE TREN video (khong day layout), nen video khong bao gio bi xe dich
        ytSuggestOverlay = FrameLayout(this)
        ytSuggestOverlay.elevation = p(12).toFloat()
        root.addView(ytSuggestOverlay, FrameLayout.LayoutParams(0, -2))
    }

    /** Dat bang goi y ngay duoi hang chip (vi tri cua ytSuggestHolder, cao 0), de len tren video. */
    private fun ytPositionSuggest() {
        if (!ytMode || !::ytSuggestOverlay.isInitialized || !::ytSuggestHolder.isInitialized) return
        if (ytSuggestHolder.width == 0) return
        val a = IntArray(2)
        val b = IntArray(2)
        ytSuggestHolder.getLocationInWindow(a)
        root.getLocationInWindow(b)
        val lp = ytSuggestOverlay.layoutParams as FrameLayout.LayoutParams
        val l = a[0] - b[0]
        val t = a[1] - b[1]
        if (lp.width == ytSuggestHolder.width && lp.leftMargin == l && lp.topMargin == t) return
        lp.width = ytSuggestHolder.width
        lp.leftMargin = l
        lp.topMargin = t
        lp.gravity = Gravity.TOP or Gravity.START
        ytSuggestOverlay.layoutParams = lp
    }

    // ------------------------------------------------------------------ video box: nho <-> toan man hinh

    private fun applyVideoBox() {
        val lp = videoBox.layoutParams as FrameLayout.LayoutParams
        var w = -1
        var h = -1
        var l = 0
        var t = 0
        if (!fullscreen) {
            val sl = activeSlot()
            if (sl.width == 0 || sl.height == 0) return
            val a = IntArray(2)
            val b = IntArray(2)
            sl.getLocationInWindow(a)
            root.getLocationInWindow(b)
            w = sl.width
            h = sl.height
            l = a[0] - b[0]
            t = a[1] - b[1]
        }
        if (lp.width == w && lp.height == h && lp.leftMargin == l && lp.topMargin == t) return
        lp.width = w
        lp.height = h
        lp.leftMargin = l
        lp.topMargin = t
        lp.gravity = Gravity.TOP or Gravity.START
        videoBox.layoutParams = lp
    }

    private fun enterFullscreen() {
        if (fullscreen) return
        val st = lastUi.state
        if (st != PState.PLAYING && st != PState.PAUSED) return
        fullscreen = true
        countdownTv.visibility = View.GONE
        savedFocus = currentFocus
        pop(currentFocus, false)
        dash.visibility = View.INVISIBLE
        videoFsBtn.visibility = View.GONE
        resTag.visibility = View.GONE
        nowBadge.visibility = View.GONE
        applyVideoBox()
        fitSurface()
    }

    private fun exitFullscreen() {
        if (!fullscreen) return
        fullscreen = false
        lastControlAt = SystemClock.elapsedRealtime()
        dash.visibility = View.VISIBLE
        videoFsBtn.visibility = View.VISIBLE
        resTag.visibility = View.VISIBLE
        nowBadge.visibility = View.VISIBLE
        applyVideoBox()
        fitSurface()
        dash.requestLayout()
        dash.invalidate()
        val target = savedFocus?.takeIf { it.isAttachedToWindow }
            ?: cardViews.firstOrNull() ?: videoFsBtn
        target.post { target.requestFocus() }
    }

    private fun fitSurface() {
        val rw = videoBox.width
        val rh = videoBox.height
        if (rw == 0 || rh == 0 || vw == 0 || vh == 0) return
        val ar = vw * par / vh
        var w = rw
        var h = (rw / ar).toInt()
        if (h > rh) {
            h = rh
            w = (rh * ar).toInt()
        }
        val lp = surface.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            lp.gravity = Gravity.CENTER
            surface.layoutParams = lp
        }
    }

    // ------------------------------------------------------------------ rendering

    private fun renderUi(u: UiState) {
        lastUi = u
        val playing = u.state == PState.PLAYING || u.state == PState.PAUSED
        if (playing) inSession = true
        else if (u.state == PState.IDLE || u.state == PState.ERROR) inSession = false
        val showIframe = u.iframe && u.state != PState.IDLE
        val showBlank = !showIframe && !playing &&
            (u.state == PState.IDLE || u.state == PState.ERROR || (u.state == PState.RESOLVING && !inSession))
        web?.visibility = if (showIframe && watch?.active != true) View.VISIBLE else View.GONE
        watch?.show(showIframe)
        // Nen cho SPlayer: hien bat cu luc nao chua phat hoac dang chuyen bai (thay man hinh den)
        val showWall = !showIframe && !playing
        surface.visibility = if (showIframe || showWall) View.INVISIBLE else View.VISIBLE
        if (::idleBg.isInitialized) idleBg.visibility = if (showWall) View.VISIBLE else View.GONE

        val msg: String? = when {
            u.message == "net" -> "MẤT MẠNG — đang chờ nối lại để phát tiếp…"
            u.message == "endnet" -> "SẮP HẾT BÀI — đang mất mạng nên bài kế tiếp chưa phát được. Sẽ tự phát khi có mạng lại."
            u.state == PState.ERROR -> "Không phát được bài này, đang chuyển bài…"
            u.state == PState.IDLE -> ""
            u.state == PState.RESOLVING && !inSession -> "Đang tải bài hát…"
            else -> null
        }
        idle.text = msg ?: ""
        idle.visibility = if (msg.isNullOrEmpty()) View.GONE else View.VISIBLE
        // Co thong bao (loi, mat mang...): them dai toi o day cho chu de doc
        idle.background = if (msg.isNullOrEmpty()) null else GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xBF000000.toInt()))
        idle.setPadding(p(20), p(70), p(20), p(14))
        nowBadge.text = if (u.state == PState.PAUSED) "ĐANG TẠM DỪNG" else "ĐANG PHÁT"
        playIcon.set(if (u.state == PState.PAUSED) "play" else "pause")
        if (::ytPlayIcon.isInitialized) ytPlayIcon.set(if (u.state == PState.PAUSED) "play" else "pause")
        ytSyncWatch()

        titleTv.text = u.nowTitle ?: "Chưa có bài hát"
        subTv.text = core?.controller?.currentItem()?.channel ?: ""
        renderNowFav()
        if (u.state == PState.IDLE) exitFullscreen()
        refreshQueue()
    }


    private fun refreshQueue() {
        val c = core ?: return
        val items = c.controller.queueItems()
        val sig = items.joinToString("|") { it.itemId + it.title + (if (isFav(it.videoId)) "*" else "") }
        queueCount.text = "${items.size} bài"
        val totalSec = items.sumOf { it.durationSec }
        val m = totalSec / 60
        queueTotal.text = when {
            items.isEmpty() -> "Hàng đợi trống"
            totalSec <= 0 -> "Tổng thời gian: —"
            m < 60 -> "Tổng thời gian: ${maxOf(1, m)} phút"
            else -> "Tổng thời gian: ${m / 60} giờ ${m % 60} phút"
        }
        if (sig == lastQueueSig) return
        lastQueueSig = sig
        // Nho nut dang giu tieu diem (hang, nut) de tra lai sau khi ve lai danh sach
        var fr = -1
        var fb = 0
        queueBtns.forEachIndexed { r, btns -> btns.forEachIndexed { b, v -> if (v.hasFocus()) { fr = r; fb = b } } }
        val want = pendingQFocus
        pendingQFocus = null
        queueBox.removeAllViews()
        queueBtns.clear()
        if (items.isEmpty()) {
            val e = lbl("Chưa có bài nào chờ.\nChọn bài ở bên trái, dán link hoặc dùng điện thoại để thêm.", 19, MUTED)
            e.setPadding(p(8), p(20), p(8), 0)
            queueBox.addView(e, lin(-1, -2))
            return
        }
        items.forEachIndexed { i, qi ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.TOP
            row.setPadding(p(8), p(8), p(8), p(8))
            row.background = box(0x00000000, 18)
            row.addView(lbl("${i + 1}", 22, MUTED, true), lin(p(30), -2, t = 4))
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setBackgroundColor(THUMB)
            Img.load(iv, Util.thumb(qi.videoId))
            row.addView(iv, lin(p(100), p(56)))
            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.addView(lbl(qi.title, 22, TXT, true, 1), lin(-1, -2))
            info.addView(
                lbl(
                    (if (qi.addedBy.isNullOrBlank()) "Tự động đề xuất" else "Yêu cầu từ: ${qi.addedBy}") +
                        (if (qi.durationSec > 0) " · ${mmss(qi.durationSec * 1000L)}" else ""),
                    18, MUTED, false, 1
                ),
                lin(-1, -2, t = 2)
            )
            val btnRow = LinearLayout(this)
            btnRow.orientation = LinearLayout.HORIZONTAL
            val bPlay = qBtn("play", true, qi, true) { playQueueItem(qi) }
            val fav = isFav(qi.videoId)
            val bFav = qBtn("heart", false, qi, true) {
                val hit = SearchHit(qi.videoId, qi.title, qi.channel, qi.durationSec)
                if (isFav(qi.videoId)) {
                    confirmDanger("BỎ YÊU THÍCH VIDEO?", qi.title, "Video sẽ bị xoá khỏi tab Video trong Yêu thích.", "BỎ YÊU THÍCH") {
                        removeFav(hit)
                        refreshQueue()
                    }
                } else {
                    addFav(hit)
                    refreshQueue()
                }
            }
            ((bFav as FrameLayout).getChildAt(0) as? IconView)?.set("heart", if (fav) PINK else MUTED)
            // Tu hang so 3 tro xuong co them nut "len hang dau" (dua bai len vi tri 1 cua hang doi)
            val bTop = if (i >= 2) qBtn("top", false, qi, true) {
                pendingQFocus = Pair(0, 0)
                moveQueueItem(qi, 0)
            } else null
            val bUp = qBtn("up", false, qi, i > 0) {
                val ni = i - 1
                pendingQFocus = Pair(ni, if (ni >= 2) 3 else 2)
                moveQueueItem(qi, ni)
            }
            val bDown = qBtn("down", false, qi, i < items.size - 1) {
                val ni = i + 1
                pendingQFocus = Pair(ni, if (ni >= 2) 4 else 3)
                moveQueueItem(qi, ni)
            }
            val bDel = qBtn("trash", false, qi, true) { removeQueueItem(qi) }
            val all = listOfNotNull(bPlay, bFav, bTop, bUp, bDown, bDel)
            val bw = if (all.size > 5) 38 else 46
            all.forEachIndexed { k, v -> btnRow.addView(v, lin(p(bw), p(42), r = if (k < all.size - 1) (if (all.size > 5) 4 else 6) else 0)) }
            info.addView(btnRow, lin(-2, -2, t = 8))
            row.addView(info, lin(0, -2, 1f, l = 12))
            row.setOnClickListener { playQueueItem(qi) }
            row.isFocusable = false
            queueBox.addView(row, lin(-1, -2, b = 6))
            queueBtns.add(ArrayList(all))
        }
        val tgt = want ?: if (fr >= 0) Pair(fr, fb) else null
        if (tgt != null && queueBtns.isNotEmpty()) {
            val r = tgt.first.coerceIn(0, queueBtns.size - 1)
            queueBtns[r].getOrNull(tgt.second)?.requestFocus()
        }
    }

    private fun moveQueueItem(item: QueueItem, newIndex: Int) {
        try {
            core?.controller?.reorder(item.itemId, newIndex)
        } catch (e: ApiError) {
            pendingQFocus = null
        }
    }


    private fun playQueueItem(item: QueueItem) {
        try {
            core?.controller?.playNow(item.itemId)
        } catch (e: ApiError) {
            toast("Bài này không còn trong hàng đợi")
        }
    }

    private fun removeQueueItem(item: QueueItem) {
        try {
            core?.controller?.remove(item.itemId)
            toast("Đã xoá khỏi hàng đợi")
        } catch (e: ApiError) {
        }
    }

    // ------------------------------------------------------------------ search grid

    private fun renderSearch(sv: SearchState) {
        if (favMode) {
            // Dang xem Yeu thich: giu nguyen, tru khi co tim kiem moi (vd tu dien thoai)
            if (sv.query == favSearchQuery) return
            leaveFavMode()
        }
        if (homeMode) {
            // Dang o Trang chu: giu nguyen, tru khi co tim kiem moi (vd tu dien thoai)
            if (sv.query == homeSearchQuery) return
            leaveHomeMode()
        }
        ensureHomeHead()
        homeHead.visibility = if (SearchService.isSubQuery(sv.query)) View.GONE else View.VISIBLE
        val dq = SearchService.displayQuery(sv.query)
        val isPlQ = sv.query.startsWith("pl:")
        val isChQ = sv.query.startsWith("ch:")
        status.text = when {
            sv.loading && sv.results.isEmpty() -> if (isChQ) "Đang tải video của kênh…" else if (isPlQ) "Đang mở danh sách phát…" else "Đang tìm “$dq”…"
            sv.error != null && sv.results.isEmpty() -> "Không tìm được: ${sv.error}"
            sv.query.isEmpty() -> "Bấm Danh Mục hoặc gõ tên bài hát để tìm"
            sv.results.isEmpty() -> "Không có kết quả cho “$dq”"
            else -> (if (isChQ) "Tất cả video của “$dq” · BACK để quay lại" else if (isPlQ) "Danh sách phát “$dq” · BACK để quay lại" else if (sv.query.startsWith("rel:")) "$dq · BACK để quay lại" else "Kết quả cho “$dq”") +
                (if (sv.source == "remote") " · từ điện thoại" else "") +
                (if (sv.loading) " · đang tải thêm…" else "")
        }
        if (!searchEt.hasFocus() && dq != searchEt.text.toString()) {
            suppressTextWatch = true
            searchEt.setText(dq)
            suppressTextWatch = false
        }
        if (sv.source == "remote") syncCatToQuery(sv.query)
        updateFilterBar(sv)

        val res = sv.results
        val same = sv.query == shownQuery && res.size == shownCount && res.firstOrNull()?.videoId == shownFirst
        if (same) {
            // Khong co bai moi (vd trang tai ve bi loc het / loi mang): cap nhat nut "tai them" roi tu tai tiep neu dang o cuoi
            updateMoreFooter(sv, false)
            maybeAutoLoadMore(sv)
            return
        }
        val footerHadFocus = moreView?.hasFocus() == true
        (moreView?.parent as? ViewGroup)?.removeView(moreView)
        val append = sv.query == shownQuery && shownCount > 0 && res.size > shownCount &&
            res.firstOrNull()?.videoId == shownFirst

        val fIdx = (currentFocus?.tag as? CardTag)?.index ?: -1
        val from = if (append) shownCount else 0
        val cols = effCols()
        val startRow = from / cols
        while (gridBox.childCount > startRow) gridBox.removeViewAt(gridBox.childCount - 1)
        while (cardViews.size > startRow * cols) cardViews.removeAt(cardViews.size - 1)
        var i = startRow * cols
        while (i < res.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (k in 0 until cols) {
                val idx = i + k
                if (idx < res.size) {
                    val cv = makeCard(res[idx], idx)
                    row.addView(cv, lin(cardW, -2, r = if (k < cols - 1) 14 else 0))
                    cardViews.add(cv)
                } else {
                    row.addView(View(this), lin(cardW, 1))
                }
            }
            gridBox.addView(row, lin(-1, -2, b = 14))
            i += cols
        }
        shownQuery = sv.query
        shownCount = res.size
        shownFirst = res.firstOrNull()?.videoId

        updateMoreFooter(sv, true)
        if (holdingQueueBtn()) {
            // dang giu con tro tren nut an/hien hang cho: khong chuyen focus
        } else if (focusFirstCard && cardViews.isNotEmpty() && !fullscreen) {
            focusFirstCard = false // vua bam chip tren thanh loc: nhay toi bai dau tien cua ket qua moi
            cardViews[0].requestFocus()
        } else if (footerHadFocus && from < cardViews.size) cardViews[from].requestFocus() // dang o nut "tai them" -> nhay toi bai moi dau tien
        else if (fIdx >= 0 && fIdx < cardViews.size) cardViews[fIdx].requestFocus()
        else if (currentFocus == null && !fullscreen && cardViews.isNotEmpty()) cardViews[0].requestFocus()
        maybeAutoLoadMore(sv)
    }

    private var moreView: View? = null

    // ------------------------------------------------------------------ thanh loc (goi y that cua YouTube, Cung ca si)

    private fun filterChip(text: String, strong: Boolean, onOk: () -> Unit): TextView {
        val tv = lbl(text, 21, TXT, true, 1)
        tv.gravity = Gravity.CENTER
        tv.setPadding(p(22), 0, p(22), 0)
        tv.maxWidth = p(400)
        focusable(
            tv,
            box(if (strong) 0x55FF1744 else PANEL, 26, 2, if (strong) RED else BORDER),
            box(FOCUS_CARD, 26, 4, CYAN)
        )
        tv.setOnClickListener { onOk() }
        return tv
    }

    private fun clearSuggestChips() {
        while (filterRow.childCount > 1) filterRow.removeViewAt(filterRow.childCount - 1)
    }

    private fun addSuggestChips(list: List<String>) {
        for (s in list) filterRow.addView(filterChip("🔎  $s", false) { applyFilter(s) }, lin(-2, p(48), r = 10))
    }

    /** Bam 1 chip goi y: tim lai bang cum do (thu hep ket qua), focus nhay toi bai dau tien cua ket qua moi. */
    private fun applyFilter(q: String) {
        focusFirstCard = true
        suppressTextWatch = true
        searchEt.setText(q)
        suppressTextWatch = false
        doTvSearch(q)
    }

    /** Lay toi da 6 goi y cua YouTube, uu tien cum bat dau bang chinh cum dang tim; bo cum trung. */
    private fun pickFilterSuggestions(base: String, online: List<String>): List<String> {
        val b = TextNorm.norm(base)
        val l = online.filter { val n = TextNorm.norm(it); n.isNotEmpty() && n != b }
        val pref = l.filter { TextNorm.norm(it).startsWith(b) }
        return (pref + l.filter { it !in pref }).distinct().take(6)
    }

    private fun applySinger(h: SearchHit?) {
        if (h == null || h.channel.isBlank()) {
            singerHit = null
            singerChip.visibility = View.GONE
            return
        }
        val same = singerHit?.channel == h.channel && singerChip.visibility == View.VISIBLE
        singerHit = h
        if (!same) {
            singerChip.text = "🎤  Cùng ca sĩ · ${h.channel}"
            singerChip.visibility = View.VISIBLE
        }
    }

    private fun onCardFocused(h: SearchHit) {
        if (favMode || homeMode || h.kind != "video" || h.channel.isBlank() || h.videoId.startsWith("local:")) return
        lastCardHit = h
        if (::filterScroll.isInitialized && filterScroll.visibility == View.VISIBLE) applySinger(h)
    }

    private fun hideFilterBar() {
        if (!::filterScroll.isInitialized) return
        filterJob?.cancel()
        filterKey = ""
        filterScroll.visibility = View.GONE
    }

    /** Thanh loc chi hien khi dang xem ket qua tim kiem thuong (khong phai Trang chu, Yeu thich, playlist, kenh). */
    private fun updateFilterBar(sv: SearchState) {
        val q = sv.query
        val show = q.isNotEmpty() && !q.startsWith("pl:") && !q.startsWith("ch:") && !q.startsWith("uc:")
        if (!show) {
            hideFilterBar()
            return
        }
        filterScroll.visibility = View.VISIBLE
        if (q != filterKey) {
            filterKey = q
            filterJob?.cancel()
            lastCardHit = null
            singerHit = null
            singerChip.visibility = View.GONE
            clearSuggestChips()
            if (!q.startsWith("rel:")) {
                val base = SearchService.displayQuery(q)
                filterJob = scope.launch {
                    delay(120)
                    val online: List<String> = try {
                        withContext(Dispatchers.IO) { Suggest.online(base) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        emptyList()
                    }
                    if (filterKey != q) return@launch
                    // khong co goi y (mat mang...) thi dung 4 tu loc co dinh
                    val pick = pickFilterSuggestions(base, online).ifEmpty {
                        listOf("live", "lyrics", "remix", "hay nhất").map { "$base $it" }
                    }
                    clearSuggestChips()
                    addSuggestChips(pick)
                }
            }
        }
        // Cung ca si: bai dang chon, chua chon thi bai dau tien co ten kenh
        val tgt = lastCardHit?.takeIf { h -> sv.results.any { it.videoId == h.videoId } }
            ?: sv.results.firstOrNull { it.kind == "video" && it.channel.isNotBlank() }
        applySinger(tgt)
    }

    /** Nut/hang cuoi luoi ket qua: "▼ Tai them" (nhu YouTube cuon toi day la tai tiep). Cham/OK de tai, chi can focus toi cung tu tai. */
    private fun updateMoreFooter(sv: SearchState, rebuilt: Boolean) {
        val need = !favMode && sv.results.isNotEmpty() && (sv.hasMore || sv.error != null)
        val txt = when {
            sv.loading -> "Đang tải thêm…"
            sv.error != null -> "⚠ Lỗi mạng — bấm OK để thử lại"
            else -> "▼  Tải thêm video"
        }
        val cur = moreView
        if (!need) {
            (cur?.parent as? ViewGroup)?.removeView(cur)
            moreView = null
            return
        }
        if (cur != null && cur.parent === gridBox) {
            (cur.tag as? TextView)?.text = txt
            return
        }
        val f = FrameLayout(this)
        val tv = lbl(txt, 24, TXT, true, 1)
        tv.gravity = Gravity.CENTER
        f.addView(tv, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        f.setPadding(p(8), p(16), p(8), p(16))
        focusable(f, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        f.tag = tv
        f.setOnClickListener { tvLoadMore(true) }
        f.setOnFocusChangeListener { _, hasF -> if (hasF) tvLoadMore() }
        gridBox.addView(f, lin(-1, -2, b = 14))
        moreView = f
    }

    /** Dang xem gan cuoi danh sach (hoac danh sach qua ngan de cuon) ma con bai -> tu tai tiep, khong can doi doi focus. */
    private fun maybeAutoLoadMore(sv: SearchState) {
        if (favMode || sv.loading || !sv.hasMore || sv.error != null || sv.query.isEmpty()) return
        val fIdx = (currentFocus?.tag as? CardTag)?.index ?: -1
        val nearEnd = moreView?.hasFocus() == true || (fIdx >= 0 && fIdx >= sv.results.size - 4) || sv.results.size < 12
        if (nearEnd) gridBox.post { tvLoadMore() }
    }

    /** Doi so bai tren moi hang (1/2/3) roi ve lai luoi ket qua. */
    private fun applyGridCols(n: Int) {
        gridCols = n.coerceIn(1, 4)
        cardW = calcCardW()
        shownQuery = ""; shownCount = 0; shownFirst = null
        gridBox.removeAllViews()
        cardViews.clear()
        if (favMode) renderFavs(0) else if (homeMode) renderHome() else core?.let { renderSearch(it.controller.search.value) }
    }

    private fun makeCard(h: SearchHit, idx: Int, nCols: Int = effCols()): View {
        val horiz = nCols == 1
        val c = LinearLayout(this)
        c.orientation = if (horiz) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (horiz) c.gravity = Gravity.CENTER_VERTICAL
        c.setPadding(p(8), p(8), p(8), p(10))
        focusable(c, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        val tw = if (horiz) p(300) else calcCardWFor(nCols) - p(16)
        val th = FrameLayout(this)
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(THUMB)
        th.addView(iv, FrameLayout.LayoutParams(-1, -1))
        val isPl = h.kind == "playlist"
        if (h.durationSec > 0 || isPl) {
            val d = lbl(if (isPl) (if (h.count > 0) "☰ ${h.count} video" else "☰ Playlist") else mmss(h.durationSec * 1000L), 16, Color.WHITE, true)
            d.background = box(0xCC000000.toInt(), 6)
            d.setPadding(p(8), p(2), p(8), p(2))
            val dl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
            dl.setMargins(0, 0, p(8), p(8))
            th.addView(d, dl)
        }
        val hv = IconView(this, "heart", PINK)
        hv.tag = "heart"
        hv.visibility = if (if (isPl) isFavPlaylist(h.videoId) else isFav(h.videoId)) View.VISIBLE else View.GONE
        val hlp = FrameLayout.LayoutParams(p(30), p(30), Gravity.TOP or Gravity.START)
        hlp.setMargins(p(8), if (isPl) p(42) else p(8), 0, 0) // playlist: tim nam duoi nhan "DANH SACH PHAT"
        th.addView(hv, hlp)
        if (isPl) {
            val tagPl = lbl("DANH SÁCH PHÁT", 15, Color.WHITE, true)
            tagPl.background = box(0xCCC62828.toInt(), 6)
            tagPl.setPadding(p(8), p(2), p(8), p(2))
            val tlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
            tlp.setMargins(p(8), p(8), 0, 0)
            th.addView(tagPl, tlp)
        }
        if (!isPl) {
            val dv = FrameLayout(this)
            dv.background = box(0xCC000000.toInt(), 20, 2, 0x55FFFFFF)
            val di = IconView(this, "download", Color.WHITE)
            di.tag = "dlicon"
            dv.addView(di, FrameLayout.LayoutParams(p(22), p(22), Gravity.CENTER))
            dv.setOnClickListener { downloadHit(h) }
            dv.isFocusable = false
            val dlp = FrameLayout.LayoutParams(p(40), p(40), Gravity.TOP or Gravity.END)
            dlp.setMargins(0, p(8), p(8), 0)
            th.addView(dv, dlp)
            markDl(di, h.videoId)
        }
        c.addView(th, LinearLayout.LayoutParams(tw, tw * 9 / 16))
        if (horiz) {
            // 1 bai/hang: thumbnail ben trai, chu ben phai (khong keo thumbnail qua to)
            val tcol = LinearLayout(this)
            tcol.orientation = LinearLayout.VERTICAL
            tcol.gravity = Gravity.CENTER_VERTICAL
            tcol.addView(lbl(h.title, 26, TXT, true, 2), lin(-1, -2))
            tcol.addView(lbl(h.channel, 21, MUTED, false, 1), lin(-1, -2, t = 6))
            c.addView(tcol, lin(0, -2, 1f, l = 18, r = 10))
        } else {
            c.addView(lbl(h.title, 21, TXT, true, 1), lin(-1, -2, t = 10))
            c.addView(lbl(h.channel, 18, MUTED, false, 1), lin(-1, -2, t = 2))
        }
        c.tag = CardTag(h, idx)
        Img.load(iv, if (h.thumb.isNotEmpty()) h.thumb else Util.thumb(h.videoId))
        c.setOnClickListener { if (isPl) openPlaylist(h) else addHit(h, false) }
        // OK 1 lan = them vao hang doi; giu OK (hoac MENU) = hop menu: Yeu thich / Tai nhac / Phat ngay / Hang doi
        c.setOnLongClickListener { if (isPl) showPlaylistMenu(h) else if (ytOld()) showOldCardMenu(h) else showCardMenu(h); true }
        c.setOnFocusChangeListener { _, f ->
            if (f) {
                onCardFocused(h)
                val total = core?.controller?.search?.value?.results?.size ?: 0
                if (!favMode && !homeMode && idx >= total - 4) tvLoadMore()
                if (homeMode) {
                    // danh sach "Goi y cho ban" khong gioi han: toi gan cuoi thi tai them
                    val rb = homeRelBox
                    val row = c.parent as? ViewGroup
                    if (rb != null && row != null && row.parent === rb && rb.indexOfChild(row) >= rb.childCount - 3) homeMore?.invoke()
                }
            }
        }
        return c
    }

    // ------------------------------------------------------------------ yeu thich

    private fun isFav(id: String) = favs.any { it.videoId == id }

    private fun updateFavBtn() {
        val fill = if (favMode) PINK else 0xFFC2185B.toInt()
        focusable(favBtn, box(fill, 28), box(PINK, 28, 4, CYAN))
        if (::favBtn2.isInitialized) focusable(favBtn2, box(fill, 34), box(PINK, 34, 4, CYAN))
    }

    private fun toggleNowFav() {
        val cur = core?.controller?.currentItem()
        if (cur == null) { toast("Chưa có bài đang phát"); return }
        val hit = SearchHit(cur.videoId, cur.title, cur.channel, cur.durationSec)
        if (isFav(cur.videoId)) {
            confirmDanger("BỎ YÊU THÍCH VIDEO?", cur.title, "Video sẽ bị xoá khỏi tab Video trong Yêu thích.", "BỎ YÊU THÍCH") {
                removeFav(hit)
                renderNowFav()
                lastQueueSig = ""
                refreshQueue()
            }
            return
        }
        addFav(hit)
        renderNowFav()
        lastQueueSig = "" // ve lai hang doi de tim cua bai trung cap nhat
        refreshQueue()
    }

    private fun renderNowFav() {
        if (!::nowFavIcon.isInitialized) return
        val cur = core?.controller?.currentItem()
        val on = cur != null && isFav(cur.videoId)
        nowFavIcon.set("heart", if (on) PINK else MUTED)
        if (::ytFavIcon.isInitialized) {
            ytFavIcon.set("heart", if (on) PINK else MUTED)
            focusable(
                ytFavBtn,
                if (on) box(0x33FF4D8D, 24, 2, PINK) else box(PANEL2, 24, 2, BORDER),
                box(BTN2, 24, 4, CYAN)
            )
        }
        focusable(
            nowFavBtn,
            if (on) box(0x33FF4D8D, 24, 2, PINK) else box(PANEL2, 24, 2, BORDER),
            box(BTN2, 24, 4, CYAN)
        )
    }

    private fun refreshHearts() {
        renderNowFav()
        for (cv in cardViews) {
            val tg = cv.tag as? CardTag ?: continue
            val on = if (tg.hit.kind == "playlist") isFavPlaylist(tg.hit.videoId) else isFav(tg.hit.videoId)
            cv.findViewWithTag<View>("heart")?.visibility = if (on) View.VISIBLE else View.GONE
        }
    }

    private fun addFav(h: SearchHit) {
        val c = core ?: return
        if (isFav(h.videoId)) { toast("Bài này đã có trong Yêu thích"); return }
        favs.add(0, h)
        Favs.save(c.settings.sp, favs)
        c.controller.bumpFavVersion()
        refreshHearts()
        toast("❤ Đã thêm vào Yêu thích: ${h.title}")
    }

    private fun removeFav(h: SearchHit) {
        val c = core ?: return
        val pos = favs.indexOfFirst { it.videoId == h.videoId }
        if (pos < 0) return
        favs.removeAt(pos)
        Favs.save(c.settings.sp, favs)
        c.controller.bumpFavVersion()
        toast("Đã xoá khỏi Yêu thích")
        renderNowFav()
        if (favMode) renderFavs(pos)
    }

    /** Mot kenh da dang ky: kenh dang ky ngay trong app (co ma 1 video) hoac nhap tu Takeout (co ma kenh UC...). */
    private class SubEntry(val name: String, val videoId: String, val ucId: String)

    /** Danh sach dang ky chung: kenh dang ky trong app truoc, roi kenh nhap tu Takeout (khong trung ten). */
    private fun subscriptionList(): List<SubEntry> {
        val c = core ?: return emptyList()
        val out = ArrayList<SubEntry>()
        val seen = HashSet<String>()
        for (f in favChannels) if (seen.add(TextNorm.norm(f.name))) out.add(SubEntry(f.name, f.videoId, ""))
        for (sc in Subs.load(c.settings.sp)) if (seen.add(TextNorm.norm(sc.name))) out.add(SubEntry(sc.name, "", sc.id))
        return out
    }

    private fun isFavChannel(name: String): Boolean {
        val c = core
        if (favChannels.any { it.name.equals(name, true) }) return true
        if (c == null) return false
        val key = TextNorm.norm(name)
        return Subs.load(c.settings.sp).any { TextNorm.norm(it.name) == key }
    }

    /** Dang ky kenh: luu ngay trong app, khong can dang nhap YouTube. */
    private fun addFavChannel(h: SearchHit) {
        val c = core ?: return
        if (isFavChannel(h.channel)) { toast("Bạn đã đăng ký kênh này rồi"); return }
        favChannels.add(0, FavChannel(h.channel, h.videoId))
        FavChannels.save(c.settings.sp, favChannels)
        toast("✅ Đã đăng ký kênh: ${h.channel}")
    }

    private fun removeFavChannel(name: String) {
        val c = core ?: return
        val a = favChannels.removeAll { it.name.equals(name, true) }
        val b = Subs.removeByName(c.settings.sp, name)
        if (!a && !b) return
        if (a) FavChannels.save(c.settings.sp, favChannels)
        toast("Đã huỷ đăng ký kênh: $name")
        if (favMode) renderFavs(curFavIdx())
    }

    /** Nut kenh dang ky o tab Dang ky: OK = xem video cua kenh, giu OK = huy dang ky. */
    private fun makeChannelChip(se: SubEntry): View {
        val b = lbl("📺  ${se.name}", 22, TXT, true, 1)
        b.gravity = Gravity.CENTER_VERTICAL
        b.setPadding(p(20), 0, p(20), 0)
        focusable(b, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        b.setOnClickListener {
            leaveFavMode()
            if (se.ucId.isNotBlank()) openChannelQuery("uc:" + se.ucId) else openChannel(SearchHit(se.videoId, "", se.name, 0))
        }
        b.setOnLongClickListener {
            confirmDanger("HUỶ ĐĂNG KÝ KÊNH?", se.name, "Kênh sẽ bị xoá khỏi tab Đăng ký trong Yêu thích.", "HUỶ ĐĂNG KÝ") { removeFavChannel(se.name) }
            true
        }
        return b
    }

    private fun showFavorites() {
        val c = core ?: return
        searchJob?.cancel()
        hideSuggest()
        hideFilterBar()
        if (!favMode) favFromHome = homeMode
        leaveHomeMode()
        homeHead.visibility = View.GONE
        favMode = true
        favFooter.visibility = View.VISIBLE
        updateBackupInfo()
        favSearchQuery = c.controller.search.value.query
        selCat = -1
        renderCats()
        updateFavBtn()
        renderFavs(0)
    }

    private fun leaveFavMode() {
        if (!favMode) return
        favMode = false
        favFooter.visibility = View.GONE
        updateFavBtn()
        shownQuery = ""; shownCount = 0; shownFirst = null
        gridBox.removeAllViews()
        cardViews.clear()
    }

    private val REQ_STORAGE = 4711
    private var storageAsked = false

    private fun missingStoragePerms(): List<String> {
        val need = when {
            Build.VERSION.SDK_INT >= 33 -> emptyList()
            Build.VERSION.SDK_INT >= 29 -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            else -> listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    /** Xin quyen luu tru (1 lan moi lan mo app) de sao/doc backup ngoai. Tra ve true neu vua hien hop xin quyen. */
    private fun askStoragePerms(): Boolean {
        val m = missingStoragePerms()
        if (m.isEmpty() || storageAsked) return false
        storageAsked = true
        requestPermissions(m.toTypedArray(), REQ_STORAGE)
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_STORAGE) return
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                val imp = FavBackup.syncExternal(this@MainActivity)
                val mir = FavBackup.mirrorAll(this@MainActivity)
                Pair(imp, mir)
            }
            if (::backupInfoTv.isInitialized) updateBackupInfo()
            if (r.first > 0) toast("Đã tìm thấy ${r.first} bản backup trong Tải xuống, xem trong Backup Center")
            else if (r.second > 0) toast("Đã sao backup ra Tải xuống/YoutubePlayer-Backup")
        }
    }

    private fun fmtBackupDate(i: FavBackupInfo): String =
        SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault()).format(Date(i.ts))

    private fun fmtBackupCounts(i: FavBackupInfo): String = "${i.pls} danh sách phát · ${i.vids} video · ${i.chs} kênh"

    private fun updateBackupInfo() {
        val l = FavBackup.list(this)
        backupInfoTv.text = if (l.isEmpty()) "Chưa có bản backup nào"
        else "${l.size} bản backup · gần nhất: ${fmtBackupDate(l[0])} · ${fmtBackupCounts(l[0])}"
    }

    /** Nut Backup: tao THEM 1 ban backup moi (ca 3 tab), khong ghi de ban cu. */
    private fun doFavBackup() {
        val c = core ?: return
        if (favPls.isEmpty() && favs.isEmpty() && favChannels.isEmpty()) {
            toast("Yêu thích đang trống, chưa có gì để backup")
            return
        }
        val asked = askStoragePerms()
        val r = FavBackup.create(this, c.settings.sp)
        when (r.status) {
            "ok" -> toast(
                "💾 Đã backup Yêu thích: ${fmtBackupCounts(r.info!!)} (hiện có ${FavBackup.list(this).size} bản)" +
                    when {
                        r.external -> "\nĐã sao ra Tải xuống/YoutubePlayer-Backup (còn khi gỡ app)"
                        asked -> "\nHãy cấp quyền lưu trữ để sao backup ra Tải xuống"
                        else -> "\nChưa sao được ra Tải xuống (chưa có quyền lưu trữ)"
                    }
            )
            "same" -> toast("Bản backup mới nhất đã giống hệt Yêu thích hiện tại, không cần backup thêm")
            "full" -> toast("Đã đủ ${FavBackup.MAX} bản backup, hãy xoá bớt trong Backup Center")
            else -> toast("Không backup được, thử lại")
        }
        updateBackupInfo()
    }

    /** Nut Khoi phuc: 0 ban -> bao; 1 ban -> hoi xac nhan luon; nhieu ban -> mo Backup Center de chon. */
    private fun doFavRestore() {
        FavBackup.syncExternal(this)
        val l = FavBackup.list(this)
        when {
            l.isEmpty() -> toast("Chưa có bản backup nào để khôi phục")
            l.size == 1 -> restoreWithConfirm(l[0]) {}
            else -> openBackupCenter()
        }
    }

    private fun restoreWithConfirm(b: FavBackupInfo, beforeRestore: () -> Unit) {
        confirmDanger(
            "KHÔI PHỤC YÊU THÍCH?", "Backup lúc ${fmtBackupDate(b)}",
            "Cả 3 tab sẽ trở về đúng như lúc backup (${fmtBackupCounts(b)}). Nội dung Yêu thích hiện tại sẽ bị thay thế.\nCần giữ bản hiện tại? Bấm GIỮ LẠI rồi “Sao lưu” trước.",
            "KHÔI PHỤC"
        ) {
            beforeRestore()
            performRestore(b)
        }
    }

    private fun performRestore(b: FavBackupInfo) {
        val c = core ?: return
        if (!FavBackup.restore(this, c.settings.sp, b.ts)) { toast("Không khôi phục được, thử lại"); return }
        favs.clear(); favs.addAll(Favs.load(c.settings.sp))
        favChannels.clear(); favChannels.addAll(FavChannels.load(c.settings.sp))
        loadPins()
        favPls.clear(); favPls.addAll(FavPlaylists.load(c.settings.sp))
        c.controller.bumpFavVersion()
        refreshHearts()
        lastQueueSig = ""
        refreshQueue()
        if (favMode) renderFavs(0, true)
        updateBackupInfo()
        toast("♻ Đã khôi phục Yêu thích: ${fmtBackupCounts(b)}")
    }

    /** Popup Backup Center: moi ban backup 1 hang (theo ngay gio), moi hang co nut Khoi phuc va Xoa. */
    private fun openBackupCenter() {
        askStoragePerms()
        FavBackup.syncExternal(this)
        val list = FavBackup.list(this)
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🗂  Backup Center", 34, TXT, true, 1), lin(-1, -2))
        body.addView(
            lbl(
                (if (list.isEmpty()) "Chưa có bản backup nào. Bấm “Sao lưu” ở trang Yêu thích để tạo." else "${list.size} bản backup · mới nhất ở trên") +
                    "\n" + (if (BackupMirror.canWrite(this)) "Mỗi bản còn được sao ra Tải xuống/YoutubePlayer-Backup, còn nguyên khi gỡ app."
                    else "Chưa có quyền lưu trữ nên chưa sao ra Tải xuống."),
                20, MUTED, false, 3
            ),
            lin(-1, -2, t = 6, b = 14)
        )
        var dlg: AlertDialog? = null
        fun btn(text: String, red: Boolean, act: () -> Unit): TextView {
            val b = lbl(text, 22, if (red) Color.WHITE else TXT, true, 1)
            b.gravity = Gravity.CENTER
            focusable(
                b,
                if (red) box(RED, 16) else box(BTN, 16, 2, BTN_BORDER),
                box(if (red) RED else FOCUS2, 16, 4, CYAN)
            )
            b.setOnClickListener { act() }
            return b
        }
        var firstBtn: View? = null
        val listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        for (b in list) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(p(16), p(10), p(12), p(10))
            row.background = box(PANEL, 18, 2, BORDER)
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.addView(lbl(fmtBackupDate(b), 28, TXT, true, 1), lin(-1, -2))
            col.addView(lbl(fmtBackupCounts(b), 20, MUTED, false, 1), lin(-1, -2, t = 2))
            row.addView(col, lin(0, -2, 1f))
            val rs = btn("♻ Khôi phục", false) {
                restoreWithConfirm(b) { dlg?.dismiss() }
            }
            val dl = btn("🗑 Xoá", true) {
                confirmDanger(
                    "XOÁ BẢN BACKUP?", "Backup lúc ${fmtBackupDate(b)}",
                    "Bản backup này (${fmtBackupCounts(b)}) sẽ bị xoá vĩnh viễn, không lấy lại được.", "XOÁ"
                ) {
                    FavBackup.delete(this, b.ts)
                    toast("Đã xoá bản backup")
                    dlg?.dismiss()
                    updateBackupInfo()
                    openBackupCenter()
                }
            }
            row.addView(rs, lin(p(190), p(56), l = 12))
            row.addView(dl, lin(p(130), p(56), l = 10))
            listBox.addView(row, lin(-1, -2, b = 10))
            if (firstBtn == null) firstBtn = rs
        }
        if (list.isNotEmpty()) {
            val sv = ScrollView(this)
            sv.isVerticalScrollBarEnabled = false
            sv.addView(listBox, FrameLayout.LayoutParams(-1, -2))
            body.addView(sv, lin(-1, minOf(list.size, 5) * p(92)))
        }
        val close = btn("ĐÓNG", false) { dlg?.dismiss() }
        body.addView(close, lin(-1, p(60), t = 8))
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(p(28), p(24), p(28), p(24))
        wrap.addView(body, lin(-1, -2))
        val d = track(AlertDialog.Builder(this).setView(wrap))
        d.window?.setBackgroundDrawable(box(PANEL2, 28, 4, CYAN))
        d.window?.setLayout(p(920), ViewGroup.LayoutParams.WRAP_CONTENT)
        d.window?.setGravity(Gravity.CENTER)
        dlg = d
        (firstBtn ?: close).requestFocus()
    }

    private fun curFavIdx(): Int = when (val t = currentFocus?.tag) {
        is CardTag -> t.index
        is PlTag -> favPls.indexOfFirst { it.id == t.fp.id }.coerceAtLeast(0)
        else -> 0
    }

    private fun renderFavs(focusIdx: Int, focusTab: Boolean = false) {
        gridBox.removeAllViews()
        cardViews.clear()
        shownQuery = "\u0000fav"; shownCount = -1; shownFirst = null
        val cols = effCols()

        // 3 nut tab o dau trang: Danh Sach Phat | Video | Kenh
        val tabViews = ArrayList<View>()
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val subList = if (favTab >= 2) subscriptionList() else emptyList()
        val subCount = if (favTab >= 2) subList.size else subscriptionList().size
        val names = listOf("☰  Danh Sách Phát (${favPls.size})", "▶  Video (${favs.size})", "📺  Đăng ký ($subCount)")
        names.forEachIndexed { i, nm ->
            val sel = i == favTab
            val tv = lbl(nm, 24, if (sel) Color.WHITE else TXT, true, 1)
            tv.gravity = Gravity.CENTER
            focusable(
                tv,
                if (sel) box(RED, 20) else box(PANEL, 20, 2, BORDER),
                box(if (sel) RED else FOCUS_CARD, 20, 4, CYAN)
            )
            tv.setOnClickListener { favTab = i; renderFavs(0, true) }
            tabViews.add(tv)
            bar.addView(tv, lin(0, p(60), 1f, r = if (i < names.size - 1) 12 else 0))
        }
        gridBox.addView(bar, lin(-1, -2, b = 16))

        val content = ArrayList<View>()
        when (favTab) {
            0 -> {
                status.text = if (favPls.isEmpty()) "Chưa có danh sách phát. Bấm “Lưu” ở khung hàng đợi để lưu cả hàng đợi, hoặc giữ OK trên một playlist khi tìm kiếm để yêu thích."
                else "☰ ${favPls.size} danh sách phát · OK: phát ngay (thay hàng đợi) · Giữ OK: menu / xoá"
                for (fp in favPls) {
                    val r = makePlaylistRow(fp)
                    content.add(r)
                    gridBox.addView(r, lin(-1, -2, b = 12))
                }
            }
            1 -> {
                status.text = if (favs.isEmpty()) "Chưa có video yêu thích. Khi tìm kiếm, giữ phím OK trên video để thêm vào đây."
                else "❤ ${favs.size} video · OK: thêm vào hàng đợi · Giữ OK: menu"
                var i = 0
                while (i < favs.size) {
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    for (k in 0 until cols) {
                        val idx = i + k
                        if (idx < favs.size) {
                            val cv = makeCard(favs[idx], idx)
                            row.addView(cv, lin(cardW, -2, r = if (k < cols - 1) 14 else 0))
                            cardViews.add(cv)
                            content.add(cv)
                        } else row.addView(View(this), lin(cardW, 1))
                    }
                    gridBox.addView(row, lin(-1, -2, b = 14))
                    i += cols
                }
            }
            else -> {
                val shownSubs = subList.take(400)
                status.text = if (subList.isEmpty()) "Chưa đăng ký kênh nào. Khi tìm kiếm, giữ OK trên video rồi chọn “Đăng ký kênh” (không cần đăng nhập)."
                else "📺 ${subList.size} kênh đăng ký · OK: xem video của kênh · Giữ OK: huỷ đăng ký" +
                    (if (subList.size > shownSubs.size) " · hiện ${shownSubs.size} kênh đầu" else "")
                var ci = 0
                while (ci < shownSubs.size) {
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    for (k in 0 until cols) {
                        val idx = ci + k
                        if (idx < shownSubs.size) {
                            val chip = makeChannelChip(shownSubs[idx])
                            content.add(chip)
                            row.addView(chip, lin(cardW, p(60), r = if (k < cols - 1) 14 else 0))
                        } else row.addView(View(this), lin(cardW, 1))
                    }
                    gridBox.addView(row, lin(-1, -2, b = 14))
                    ci += cols
                }
            }
        }
        if (fullscreen) return
        val target = if (focusTab || content.isEmpty()) tabViews[favTab] else content[focusIdx.coerceIn(0, content.size - 1)]
        target.post { target.requestFocus() }
    }

    /** Mot hang trong tab Danh Sach Phat: OK = thay hang doi bang danh sach nay va phat bai dau ngay. */
    private fun makePlaylistRow(fp: FavPlaylist): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(p(12), p(10), p(18), p(10))
        focusable(r, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(THUMB)
        r.addView(iv, lin(p(128), p(72)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_VERTICAL
        col.addView(lbl(fp.name.ifBlank { "Danh sách phát" }, 26, TXT, true, 1), lin(-1, -2))
        val sub = if (fp.plId.isNotEmpty()) "☰ Playlist YouTube" + (if (fp.count > 0) " · ${fp.count} video" else "")
        else "💾 ${fp.items.size} bài · ${fp.items.firstOrNull()?.title ?: ""}"
        col.addView(lbl(sub, 20, MUTED, false, 1), lin(-1, -2, t = 4))
        r.addView(col, lin(0, -2, 1f, l = 16))
        r.addView(lbl("▶ Phát", 22, RED, true), lin(-2, -2, l = 10))
        r.tag = PlTag(fp)
        val th = if (fp.thumb.isNotEmpty()) fp.thumb else fp.items.firstOrNull()?.let { Util.thumb(it.videoId) } ?: ""
        if (th.isNotEmpty()) Img.load(iv, th)
        r.setOnClickListener { playFavPlaylist(fp, false) }
        r.setOnLongClickListener { showFavPlMenu(fp); true }
        return r
    }

    /** Dua danh sach vao hang doi: replace = true -> thay ca hang doi va phat bai dau ngay; false -> them vao cuoi. */
    private fun playFavPlaylist(fp: FavPlaylist, append: Boolean) {
        val c = core ?: return
        if (!append) {
            // Hang doi hien tai (gom bai dang phat) se bi thay: neu chua duoc luu o dau thi phai xac nhan
            val cur = c.controller.currentItem()
            val q = c.controller.queueItems()
            val ids = (listOfNotNull(cur) + q).map { it.videoId }.distinct()
            val sig = ids.joinToString("|")
            val saved = favPls.any { it.plId.isEmpty() && it.items.joinToString("|") { x -> x.videoId } == sig }
            if (q.isNotEmpty()) {
                val note = if (saved) "Hàng đợi hiện tại (${ids.size} bài) sẽ bị thay bằng danh sách này.\n(Hàng đợi này đã được lưu trong Yêu thích nên có thể mở lại sau.)"
                else "Hàng đợi hiện tại (${ids.size} bài) CHƯA ĐƯỢC LƯU và sẽ bị mất.\nBấm GIỮ LẠI rồi nhấn “Lưu” nếu muốn giữ."
                confirmDanger(
                    "THAY HÀNG ĐỢI HIỆN TẠI?", fp.name, note,
                    yesText = "PHÁT & THAY"
                ) { runFavPlaylist(fp, false) }
                return
            }
        }
        runFavPlaylist(fp, append)
    }

    private fun runFavPlaylist(fp: FavPlaylist, append: Boolean) {
        val c = core ?: return
        scope.launch {
            try {
                val hits = if (fp.plId.isNotEmpty()) {
                    toast("Đang tải danh sách phát…")
                    withContext(Dispatchers.IO) { SearchService.playlistVideos(fp.plId, 200) }
                } else fp.items
                if (hits.isEmpty()) { toast("Danh sách này đang trống"); return@launch }
                if (append) {
                    val n = c.controller.addMany(hits, "TV")
                    toast(if (n > 0) "Đã thêm $n bài vào hàng đợi" else "Không thêm được bài nào (đã có trong hàng đợi?)")
                } else {
                    val n = c.controller.replaceAndPlay(hits, "TV")
                    toast(if (n > 0) "▶ Đang phát danh sách: ${fp.name} · $n bài" else "Không phát được danh sách này")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast("Không mở được danh sách phát")
            }
        }
    }

    private fun showFavPlMenu(fp: FavPlaylist) {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(fp.name, 22, MUTED, false, 2), lin(-1, -2, b = 14))
        var dlg: AlertDialog? = null
        fun item(text: String, red: Boolean = false, act: () -> Unit) {
            body.addView(sheetBtn(text, red) { dlg?.dismiss(); act() }, lin(-1, p(56), t = 10))
        }
        item("▶  Phát ngay (thay hàng đợi)", true) { playFavPlaylist(fp, false) }
        item("＋  Thêm vào cuối hàng đợi") { playFavPlaylist(fp, true) }
        item("☰  Xem các bài bên trong") { showFavPlItems(fp) }
        item("✏  Đổi tên danh sách") { renameFavPlaylist(fp) }
        item("🗑  Xoá danh sách này") {
            confirmDanger("XOÁ DANH SÁCH PHÁT?", fp.name, "Danh sách này sẽ bị xoá khỏi Yêu thích.") { removeFavPlaylist(fp) }
        }
        dlg = showSheet(body, 560)
        (body.getChildAt(1) as? View)?.post { body.getChildAt(1).requestFocus() }
    }

    private fun renameFavPlaylist(fp: FavPlaylist) {
        val c = core ?: return
        val et = EditText(this)
        et.hint = "Tên danh sách phát"
        et.setText(fp.name)
        et.setSelection(et.text.length)
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT
        val d = track(
            AlertDialog.Builder(this)
                .setTitle("Đổi tên danh sách phát")
                .setView(et)
                .setPositiveButton("Lưu") { _, _ ->
                    val n = et.text.toString().trim().take(80)
                    val pos = favPls.indexOfFirst { it.id == fp.id }
                    if (n.isNotEmpty() && pos >= 0) {
                        favPls[pos] = favPls[pos].copy(name = n)
                        FavPlaylists.save(c.settings.sp, favPls)
                        toast("Đã đổi tên thành: $n")
                        if (favMode && favTab == 0) renderFavs(pos)
                    }
                }
                .setNegativeButton("Hủy", null)
        )
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    /** Hop chon bai de them vao 1 danh sach phat: tu Yeu thich (loc theo ten) hoac tu ket qua tim kiem. */
    private fun showSongPicker(listName: String, fromSearch: Boolean, has: () -> Set<String>, onAdd: (SearchHit) -> Boolean) {
        var dlg: AlertDialog? = null
        var src: List<SearchHit> = if (fromSearch) emptyList() else favs.filter { it.kind == "video" }
        var flt = ""
        var job: Job? = null
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(if (fromSearch) "🔍  Thêm từ tìm kiếm" else "❤  Thêm từ Yêu thích", 30, TXT, true), lin(-1, -2))
        body.addView(lbl("Vào danh sách: $listName", 17, MUTED, false, 1), lin(-1, -2, t = 6))
        val st = lbl("", 17, MUTED, false, 1)
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        fun fill() {
            val f = TextNorm.norm(flt)
            val list = if (fromSearch || f.isEmpty()) src else src.filter { TextNorm.norm(it.title).contains(f) || TextNorm.norm(it.channel).contains(f) }
            if (!fromSearch) st.text = when {
                src.isEmpty() -> "Chưa có video yêu thích."
                list.isEmpty() -> "Không có bài nào khớp."
                else -> "${list.size} bài"
            }
            lb.removeAllViews()
            val have = has()
            for (h in list.take(150)) {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(p(8), p(6), p(8), p(6))
                r.addView(IconView(this, "note", PINK), lin(p(26), p(26)))
                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                info.addView(lbl(h.title, 22, TXT, true, 1), lin(-1, -2))
                val dur = if (h.durationSec > 0) " · ${mmss(h.durationSec * 1000L)}" else ""
                info.addView(lbl("${h.channel}$dur", 16, MUTED, false, 1), lin(-1, -2, t = 2))
                r.addView(info, lin(0, -2, 1f, l = 12))
                val added = h.videoId in have
                val b = iconBtn(if (added) "check" else "plus", false, if (added) GREEN else TXT, "Thêm vào danh sách") { }
                val ic = b.getChildAt(0) as IconView
                b.setOnClickListener { if (onAdd(h)) ic.set("check", GREEN) }
                r.addView(b, lin(p(56), p(46), l = 8))
                lb.addView(r, lin(-1, -2))
            }
        }
        if (fromSearch) {
            val et = filterEdit("Nhập tên bài hoặc ca sĩ rồi bấm TÌM") { }
            fun doSearch() {
                val q = et.text.toString().trim()
                if (q.isEmpty()) return
                val kara = core?.controller?.karaoke?.value ?: false
                st.text = "Đang tìm…"
                job?.cancel()
                job = scope.launch {
                    try {
                        val r = withContext(Dispatchers.IO) { SearchService.search(q, 0, kara) }
                        if (dlg?.isShowing != true) return@launch
                        src = r.first.filter { it.kind == "video" }
                        st.text = if (src.isEmpty()) "Không thấy kết quả nào." else "${src.size} kết quả"
                        fill()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        st.text = "Không tìm được, thử lại"
                    }
                }
            }
            et.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            et.setOnEditorActionListener { _, _, _ -> doSearch(); true }
            val sr = LinearLayout(this)
            sr.orientation = LinearLayout.HORIZONTAL
            sr.gravity = Gravity.CENTER_VERTICAL
            sr.addView(et, lin(0, p(58), 1f))
            sr.addView(sheetBtn("TÌM", true) { doSearch() }, lin(p(120), p(58), l = 10))
            body.addView(sr, lin(-1, -2, t = 10))
            st.text = "Gõ tên bài rồi bấm TÌM"
        } else {
            body.addView(filterEdit("Lọc theo tên bài hoặc ca sĩ") { flt = it; fill() }, lin(-1, p(58), t = 10))
        }
        body.addView(st, lin(-1, -2, l = 6, t = 6))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(lb, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(380), t = 4))
        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        fr.gravity = Gravity.END
        fr.addView(sheetBtn("XONG", false) { dlg?.dismiss() }, lin(p(150), p(60)))
        body.addView(fr, lin(-1, -2, t = 14))
        dlg = showSheet(body, 1060)
        fill()
    }

    /** Xem cac bai ben trong 1 danh sach phat yeu thich: moi bai co icon phat ngay / them hang doi / yeu thich / xoa khoi danh sach. */
    private fun showFavPlItems(fp: FavPlaylist) {
        val c = core ?: return
        val editable = fp.plId.isEmpty() // danh sach tu hang doi: xoa duoc tung bai; playlist YouTube thi chi xem
        var hits: List<SearchHit> = if (editable) fp.items else emptyList()
        var dlg: AlertDialog? = null
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("☰  ${fp.name}", 28, TXT, true, 2), lin(-1, -2))
        val st = lbl("", 17, MUTED, false, 1)
        body.addView(st, lin(-1, -2, l = 6, t = 6))
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        fun fill() {
            st.text = if (hits.isEmpty()) "Danh sách này đang trống." else "${hits.size} bài"
            lb.removeAllViews()
            for (h in hits.take(200)) {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(p(8), p(6), p(8), p(6))
                r.addView(IconView(this, "note", PINK), lin(p(26), p(26)))
                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                info.addView(lbl(h.title, 22, TXT, true, 1), lin(-1, -2))
                val dur = if (h.durationSec > 0) " · ${mmss(h.durationSec * 1000L)}" else ""
                info.addView(lbl("${h.channel}$dur", 16, MUTED, false, 1), lin(-1, -2, t = 2))
                r.addView(info, lin(0, -2, 1f, l = 12))
                r.addView(iconBtn("play", true, Color.WHITE, "Phát ngay") {
                    playNowItem(h.videoId, h.title, h.channel, h.durationSec)
                    dlg?.dismiss()
                }, lin(p(56), p(46), l = 8))
                r.addView(iconBtn("queue_add", false, TXT, "Thêm vào hàng đợi") { addHit(h, false) }, lin(p(56), p(46), l = 8))
                r.addView(heartIconBtn(h), lin(p(56), p(46), l = 8))
                if (editable) {
                    r.addView(iconBtn("trash", false, TXT, "Xoá khỏi danh sách") {
                        confirmDanger("XOÁ BÀI KHỎI DANH SÁCH?", h.title, "Bài này sẽ bị xoá khỏi danh sách phát “${fp.name}”.") {
                            val pos = favPls.indexOfFirst { it.id == fp.id }
                            if (pos >= 0) {
                                val nl = hits.filter { it.videoId != h.videoId }
                                favPls[pos] = favPls[pos].copy(items = nl, count = nl.size)
                                FavPlaylists.save(c.settings.sp, favPls)
                                hits = nl
                                fill()
                                toast("Đã xoá khỏi danh sách phát")
                                if (favMode && favTab == 0) renderFavs(0)
                            }
                        }
                    }, lin(p(56), p(46), l = 8))
                }
                lb.addView(r, lin(-1, -2))
            }
        }
        fun addToList(h: SearchHit): Boolean {
            val pos = favPls.indexOfFirst { it.id == fp.id }
            if (pos < 0) return false
            if (hits.any { it.videoId == h.videoId }) { toast("Bài này đã có trong danh sách"); return false }
            if (hits.size >= 200) { toast("Danh sách đã đủ 200 bài"); return false }
            val nl = hits + SearchHit(h.videoId, h.title, h.channel, h.durationSec)
            favPls[pos] = favPls[pos].copy(items = nl, count = nl.size)
            FavPlaylists.save(c.settings.sp, favPls)
            hits = nl
            fill()
            toast("Đã thêm vào danh sách phát: ${h.title}")
            if (favMode && favTab == 0) renderFavs(pos)
            return true
        }
        if (editable) {
            val ar = LinearLayout(this)
            ar.orientation = LinearLayout.HORIZONTAL
            ar.addView(sheetBtn("＋  Thêm từ Yêu thích", false) {
                showSongPicker(fp.name, false, { hits.map { it.videoId }.toSet() }) { addToList(it) }
            }, lin(0, p(52), 1f, r = 10))
            ar.addView(sheetBtn("🔍  Thêm từ tìm kiếm", false) {
                showSongPicker(fp.name, true, { hits.map { it.videoId }.toSet() }) { addToList(it) }
            }, lin(0, p(52), 1f))
            body.addView(ar, lin(-1, -2, t = 10))
        }
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(lb, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(420), t = 6))
        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        fr.gravity = Gravity.END
        fr.addView(sheetBtn("ĐÓNG", false) { dlg?.dismiss() }, lin(p(150), p(60)))
        body.addView(fr, lin(-1, -2, t = 14))
        dlg = showSheet(body, 1060)
        if (editable) fill() else {
            st.text = "Đang tải danh sách phát…"
            scope.launch {
                try {
                    hits = withContext(Dispatchers.IO) { SearchService.playlistVideos(fp.plId, 200) }
                    if (dlg?.isShowing == true) fill()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    st.text = "Không tải được danh sách phát"
                }
            }
        }
    }

    /** Menu playlist trong ket qua tim kiem: mo / them vao hang doi / yeu thich. */
    private fun showPlaylistMenu(h: SearchHit) {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(h.title, 22, MUTED, false, 2), lin(-1, -2, b = 14))
        var dlg: AlertDialog? = null
        fun item(text: String, red: Boolean = false, act: () -> Unit) {
            body.addView(sheetBtn(text, red) { dlg?.dismiss(); act() }, lin(-1, p(56), t = 10))
        }
        val fav = isFavPlaylist(h.videoId)
        item(if (fav) "💔  Bỏ danh sách phát khỏi Yêu thích" else "❤  Thêm danh sách phát vào Yêu thích") {
            if (!fav) addFavPlaylist(h)
            else confirmDanger("BỎ DANH SÁCH PHÁT YÊU THÍCH?", h.title, "Danh sách phát sẽ bị xoá khỏi tab Danh Sách Phát trong Yêu thích.", "BỎ YÊU THÍCH") { removeFavPlaylistById(h.videoId) }
        }
        item("☰  Mở danh sách (xem video)", true) { openPlaylist(h) }
        item("＋  Thêm cả danh sách vào hàng đợi") { addPlaylist(h) }
        dlg = showSheet(body, 560)
        (body.getChildAt(1) as? View)?.post { body.getChildAt(1).requestFocus() }
    }

    private fun isFavPlaylist(plId: String) = favPls.any { it.plId == plId }

    private fun addFavPlaylist(h: SearchHit) {
        val c = core ?: return
        if (isFavPlaylist(h.videoId)) { toast("Danh sách phát này đã có trong Yêu thích"); return }
        val now = System.currentTimeMillis()
        favPls.add(0, FavPlaylist(now.toString(), h.title.ifBlank { "Danh sách phát" }, h.videoId, h.count, h.thumb, now, emptyList()))
        FavPlaylists.save(c.settings.sp, favPls)
        refreshHearts()
        toast("❤ Đã thêm danh sách phát vào Yêu thích: ${h.title}")
    }

    private fun removeFavPlaylistById(plId: String) {
        favPls.firstOrNull { it.plId == plId }?.let { removeFavPlaylist(it) }
    }

    private fun removeFavPlaylist(fp: FavPlaylist) {
        val c = core ?: return
        val pos = favPls.indexOfFirst { it.id == fp.id }
        if (pos < 0) return
        favPls.removeAt(pos)
        FavPlaylists.save(c.settings.sp, favPls)
        toast("Đã xoá danh sách phát")
        if (favMode) renderFavs(pos) else refreshHearts()
    }

    /** Nut "Luu" o khung hang doi: luu nguyen hang doi thanh 1 hang trong Yeu thich > Danh Sach Phat, ten theo ngay gio. */
    private fun saveQueueAsPlaylist() {
        val c = core ?: return
        // Luu ca bai dang phat (dung dau danh sach) + cac bai trong hang doi
        val items = ArrayList<QueueItem>()
        c.controller.currentItem()?.let { items.add(it) }
        items.addAll(c.controller.queueItems())
        if (items.isEmpty()) { toast("Chưa có bài đang phát hay danh sách chờ, chưa có gì để lưu"); return }
        val hits = items.map { SearchHit(it.videoId, it.title, it.channel, it.durationSec) }.distinctBy { it.videoId }
        val sig = hits.joinToString("|") { it.videoId }
        val last = favPls.firstOrNull { it.plId.isEmpty() }
        if (last != null && last.items.joinToString("|") { it.videoId } == sig) {
            toast("Danh sách này đã được lưu rồi (${last.name})")
            return
        }
        val d = Date()
        var name = SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault()).format(d)
        if (favPls.any { it.name == name }) name = SimpleDateFormat("dd/MM/yyyy · HH:mm:ss", Locale.getDefault()).format(d)
        favPls.add(0, FavPlaylist(d.time.toString(), name, "", hits.size, "", d.time, hits))
        FavPlaylists.save(c.settings.sp, favPls)
        toast("💾 Đã lưu danh sách phát $name · ${hits.size} bài (xem ở ❤ Yêu thích → Danh Sách Phát)")
        if (favMode) renderFavs(0)
    }

    /** Hop xac nhan xoa: to, ro, mau do, giua man hinh. Mac dinh focus vao "GIU LAI" de bam nham khong bi xoa. */
    private fun confirmDanger(title: String, name: String, note: String, yesText: String = "XOÁ", onYes: () -> Unit) {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.gravity = Gravity.CENTER_HORIZONTAL
        val head = lbl("⚠  $title", 40, Color.WHITE, true, 2)
        head.gravity = Gravity.CENTER
        head.background = box(RED, 22)
        head.setPadding(p(20), p(18), p(20), p(18))
        body.addView(head, lin(-1, -2))
        val t2 = lbl("“$name”", 34, RED, true, 3)
        t2.gravity = Gravity.CENTER
        body.addView(t2, lin(-1, -2, t = 26))
        val t3 = lbl(note, 24, MUTED)
        t3.gravity = Gravity.CENTER
        body.addView(t3, lin(-1, -2, t = 12))
        var dlg: AlertDialog? = null
        fun bigBtn(text: String, red: Boolean, act: () -> Unit): TextView {
            val b = lbl(text, 34, if (red) Color.WHITE else TXT, true)
            b.gravity = Gravity.CENTER
            focusable(
                b,
                if (red) box(RED, 22) else box(BTN, 22, 2, BTN_BORDER),
                box(if (red) RED else FOCUS2, 22, 6, CYAN)
            )
            b.setOnClickListener { act() }
            return b
        }
        val keep = bigBtn("GIỮ LẠI", false) { dlg?.dismiss() }
        val del = bigBtn(yesText, true) { dlg?.dismiss(); onYes() }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(keep, lin(0, p(88), 1f, r = 16))
        row.addView(del, lin(0, p(88), 1f))
        body.addView(row, lin(-1, -2, t = 30))
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(p(32), p(28), p(32), p(28))
        wrap.addView(body, lin(-1, -2))
        val d = track(AlertDialog.Builder(this).setView(wrap))
        d.window?.setBackgroundDrawable(box(PANEL, 32, 6, RED))
        d.window?.setLayout(p(860), ViewGroup.LayoutParams.WRAP_CONTENT)
        d.window?.setGravity(Gravity.CENTER)
        dlg = d
        keep.requestFocus()
    }

    private fun addHit(h: SearchHit, priority: Boolean) {
        val c = core ?: return
        when (c.controller.addFromTv(h.videoId, h.title, h.channel, h.durationSec, priority)) {
            0 -> toast("Đang phát: ${h.title}")
            1 -> toast(if (priority) "Đã thêm lên đầu hàng đợi" else "Đã thêm vào hàng đợi")
            2 -> toast("Bài này đã có trong hàng đợi")
            else -> toast("Hàng đợi đã đầy")
        }
    }

    private fun doTvSearch(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        val c = core ?: return
        hideSuggest()
        if (ytMode) { ytSearchFromBar(q); return }
        // Dan link YouTube -> them thang bai do
        if (q.contains("youtu") && Util.parseVideoId(q) != null) {
            addFromLink(q)
            return
        }
        // Dan link playlist (...list=MA) hoac chi ma playlist -> mo danh sach video cua playlist
        PlaylistLink.parse(q)?.let { id ->
            openPlaylist(SearchHit(id, "", "", 0, "playlist"))
            return
        }
        SearchHistory.add(c.settings.sp, q)
        syncCatToQuery(q)
        tvSearch(q)
    }

    /** Giu/bat/tat karaoke tu nut tren TV: doi trang thai chung roi tim lai tu khoa dang hien. */
    private fun toggleKaraokeFromTv() {
        val c = core ?: return
        val on = !c.controller.karaoke.value
        c.controller.setKaraoke(on)
        toast(if (on) "Karaoke: BẬT — mọi tìm kiếm tự thêm chữ karaoke" else "Karaoke: TẮT")
        val q = c.controller.search.value.query.trim()
        if (q.isNotEmpty()) tvSearch(q)
    }


    private fun tvSearch(q: String) {
        val c = core ?: return
        leaveFavMode()
        leaveHomeMode()
        searchJob?.cancel()
        c.controller.searchBegin(q, "tv")
        val kara = c.controller.karaoke.value
        searchJob = scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { SearchService.search(q, 0, kara) }
                c.controller.searchDone(q, "tv", 0, r.first, r.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                c.controller.searchFail(q, "tv", (e.message ?: "lỗi mạng").take(100))
            }
        }
    }

    private fun tvLoadMore(retry: Boolean = false) {
        val c = core ?: return
        val s = c.controller.search.value
        if (s.loading || !s.hasMore || s.query.isEmpty()) return
        if (s.error != null && !retry) return // dang loi: cho nguoi dung bam OK thu lai (tranh lap vo han)
        val q = s.query
        val page = s.page + 1
        c.controller.searchLoadingMore()
        val kara = c.controller.karaoke.value
        searchJob = scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { SearchService.search(q, page, kara) }
                c.controller.searchDone(q, s.source, page, r.first, r.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                c.controller.searchMoreFail(q, (e.message ?: "lỗi mạng").take(100)) // giu ket qua + hasMore de thu lai
            }
        }
    }

    /** OK tren mot playlist: mo danh sach video cua playlist (cuon het thi tu tai them, nhu YouTube). */
    private fun openPlaylist(h: SearchHit) {
        val c = core ?: return
        if (ytMode) { ytRunSearch("pl:" + h.videoId, true); return }
        val cur = c.controller.search.value.query
        if (!SearchService.isSubQuery(cur)) {
            plReturn = cur.takeIf { it.isNotEmpty() }
            plReturnHome = homeMode
        }
        tvSearch("pl:" + h.videoId)
    }

    /** Menu -> "Xem video kênh này": tự tải toàn bộ video của kênh (không phải tìm theo tên kênh). BACK để quay lại. */
    private fun openChannel(h: SearchHit) = openChannelQuery("ch:" + h.videoId)

    /** Mo video cua kenh theo "ch:<ma video>" hoac "uc:<ma kenh>"; BACK quay lai ket qua truoc. */
    private fun openChannelQuery(q: String) {
        val c = core ?: return
        if (ytMode) { ytRunSearch(q, true); return }
        val cur = c.controller.search.value.query
        if (!SearchService.isSubQuery(cur)) {
            plReturn = cur.takeIf { it.isNotEmpty() }
            plReturnHome = homeMode
        }
        tvSearch(q)
    }

    /** Giu OK / MENU tren mot playlist: them toan bo video (toi da 100) vao hang doi. */
    private fun addPlaylist(h: SearchHit) {
        val c = core ?: return
        toast("Đang thêm danh sách phát…")
        scope.launch {
            try {
                val hits = withContext(Dispatchers.IO) { SearchService.playlistVideos(h.videoId, 100) }
                val n = c.controller.addMany(hits, "TV")
                toast(if (n > 0) "Đã thêm $n bài vào hàng đợi" else "Không thêm được bài nào (đã có trong hàng đợi?)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast("Không mở được danh sách phát")
            }
        }
    }

    // ------------------------------------------------------------------ categories

    private fun renderCats() {
        var fIdx = -1
        for (k in 0 until catBox.childCount) if (catBox.getChildAt(k).hasFocus()) fIdx = k
        catBox.removeAllViews()
        cats.forEachIndexed { i, ct ->
            val sel = i == selCat
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(p(20), 0, p(20), 0)
            focusable(
                row,
                box(if (sel) RED else Color.TRANSPARENT, 22),
                box(if (sel) RED else FOCUS, 22, 3, CYAN)
            )
            row.addView(IconView(this, "note", if (sel) Color.WHITE else MUTED), lin(p(28), p(28)))
            row.addView(lbl(ct.name, 24, if (sel) Color.WHITE else TXT2, sel, 1), lin(0, -2, 1f, l = 14))
            row.setOnClickListener { selectCat(i) }
            // Moi the loai (ke ca 5 the loai co dinh) deu co nut Xoa
            row.setOnLongClickListener { confirmDeleteCat(i); true }
            val del = lbl("Xoá", 18, TXT, true)
            del.gravity = Gravity.CENTER
            del.setPadding(p(14), p(4), p(14), p(4))
            focusable(del, box(0x55FF1744, 16, 2, RED), box(RED, 16, 3, CYAN))
            del.setOnClickListener { confirmDeleteCat(i) }
            row.addView(del, lin(-2, p(38), l = 8))
            // Remote TV: nut "Xoa" nam trong hang nen Android khong tu nhay vao duoc -> tu dieu huong
            // Phai: hang -> Xoa | Trai: Xoa -> hang | Len/Xuong: giua cac nut Xoa
            row.setOnKeyListener { _, keyCode, ev ->
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (ev.action == KeyEvent.ACTION_DOWN) del.requestFocus()
                    true
                } else false
            }
            del.setOnKeyListener { _, keyCode, ev ->
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (ev.action == KeyEvent.ACTION_DOWN) row.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val step = if (keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                        val nextRow = catBox.getChildAt(i + step) as? ViewGroup
                        val nextDel = nextRow?.getChildAt(nextRow.childCount - 1)
                        if (nextDel != null) {
                            if (ev.action == KeyEvent.ACTION_DOWN) nextDel.requestFocus()
                            true
                        } else false
                    }
                    else -> false
                }
            }
            catBox.addView(row, lin(-1, p(58), b = 6))
        }
        if (fIdx >= 0 && catBox.childCount > 0) catBox.getChildAt(minOf(fIdx, catBox.childCount - 1)).requestFocus()
    }

    private fun selectCat(i: Int) {
        val ct = cats.getOrNull(i) ?: return
        if (catDialog?.isShowing == true) catDialog?.dismiss()
        selCat = i
        renderCats()
        hideSuggest()
        suppressTextWatch = true
        searchEt.setText(ct.q)
        suppressTextWatch = false
        tvSearch(ct.q)
    }

    /** Neu tu khoa trung voi mot the loai thi to sang do, khong thi bo chon. */
    private fun syncCatToQuery(q: String) {
        val idx = cats.indexOfFirst { it.q.equals(q.trim(), ignoreCase = true) }
        if (idx != selCat) {
            selCat = idx
            renderCats()
        }
    }

    private fun createCategoryDialog() {
        val c = core ?: return
        val et = EditText(this)
        et.hint = "Ví dụ: Nhạc không lời"
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT
        val d = track(
            AlertDialog.Builder(this)
                .setTitle("Tạo thể loại mới (tên cũng là từ khoá tìm)")
                .setView(et)
                .setPositiveButton("Tạo") { _, _ ->
                    val n = et.text.toString().trim().take(40)
                    if (n.isNotEmpty() && cats.none { it.name.equals(n, true) }) {
                        cats.add(Cat(n, n, true))
                        Cats.save(c.settings.sp, cats)
                        selectCat(cats.size - 1)
                    }
                }
                .setNegativeButton("Hủy", null)
        )
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun confirmDeleteCat(i: Int) {
        val c = core ?: return
        val ct = cats.getOrNull(i) ?: return
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.gravity = Gravity.CENTER_HORIZONTAL
        body.setPadding(p(40), p(32), p(40), p(8))
        val t1 = lbl("Xoá thể loại này?", 34, TXT, true)
        t1.gravity = Gravity.CENTER
        body.addView(t1, lin(-1, -2))
        val t2 = lbl("“${ct.name}”", 30, RED, true)
        t2.gravity = Gravity.CENTER
        body.addView(t2, lin(-1, -2, t = 14))
        val t3 = lbl("Thể loại sẽ bị xoá khỏi danh mục.\nCó thể tạo lại hoặc khôi phục trong Cài đặt.", 22, MUTED)
        t3.gravity = Gravity.CENTER
        body.addView(t3, lin(-1, -2, t = 12))
        val d = track(
            AlertDialog.Builder(this)
                .setView(body)
                .setPositiveButton("XOÁ") { _, _ ->
                    val idx = cats.indexOfFirst { it === ct }
                    if (idx >= 0) {
                        cats.removeAt(idx)
                        Cats.save(c.settings.sp, cats)
                        selCat = if (selCat == idx) -1 else if (selCat > idx) selCat - 1 else selCat
                        renderCats()
                        toast("Đã xoá thể loại “${ct.name}”")
                    }
                }
                .setNegativeButton("GIỮ LẠI", null)
        )
        d.window?.setGravity(Gravity.CENTER)
        // Mac dinh dat tieu diem vao "GIU LAI" de bam nham OK khong bi xoa
        d.getButton(AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
    }

    // ------------------------------------------------------------------ periodic tick (1s)

    private fun tick(c: Core) {
        clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val now = System.currentTimeMillis()
        val connected = now - c.server.lastRemoteSeen < 8000
        remoteDot.set("dot", if (connected) GREEN else 0xFF666677.toInt())
        val who = c.controller.lastActorName()
        remoteText.text = if (connected) "Remote Đã Kết Nối" + (if (who != null) " ($who)" else "") else "Chờ điện thoại kết nối"
        remoteText.setTextColor(if (connected) GREEN else MUTED)
        if (lastConnShown != connected) {
            lastConnShown = connected
            qrDot.background = box(if (connected) GREEN else 0xFF666677.toInt(), 8)
        }

        updateNet()
        updateQr(c)
        qualText.text = "Tối đa ${c.settings.maxHeight}p · ${c.settings.backend}"

        val pg = c.controller.progress()
        val previewing = seekPrevMs >= 0 && SystemClock.elapsedRealtime() - seekPrevAt < 1500L
        val shown = if (previewing) seekPrevMs else pg[0]
        timeL.text = mmss(shown)
        timeR.text = mmss(pg[1])
        bar.frac = if (pg[1] > 0) shown.toFloat() / pg[1] else 0f
        volSlider.frac = c.controller.currentVolume() / 100f
        updateNextBanner(c, pg)
    }

    // ---- tua bang thanh truot (remote TV / cam ung) ----
    private var seekPrevMs = -1L
    private var seekPrevAt = 0L
    private var seekSentAt = 0L

    /** Trai/Phai tren thanh tua: 10s, giu phim lau hon tua 30s roi 60s moi lan. */
    private fun nudgeSeek(dir: Int, repeat: Int) {
        val c = core ?: return
        val pg = c.controller.progress()
        if (pg[1] <= 0) return
        val now = SystemClock.elapsedRealtime()
        val base = if (seekPrevMs >= 0 && now - seekPrevAt < 1500L) seekPrevMs else pg[0]
        val step = when { repeat >= 12 -> 60_000L; repeat >= 5 -> 30_000L; else -> 10_000L }
        seekPreview((base + dir * step).toFloat(), false)
    }

    private fun seekPreview(targetMs: Float, last: Boolean) {
        val c = core ?: return
        val dur = c.controller.progress()[1]
        if (dur <= 0) return
        val t = targetMs.toLong().coerceIn(0L, maxOf(0L, dur - 1500L))
        val now = SystemClock.elapsedRealtime()
        seekPrevMs = t
        seekPrevAt = now
        bar.frac = t.toFloat() / dur
        timeL.text = mmss(t)
        // Giu phim: chi gui lenh tua that moi 250ms de player khong bi don; nha phim thi gui chot
        if (last || now - seekSentAt >= 250L) {
            seekSentAt = now
            c.controller.seekTo(t, 0L)
        }
    }

    private fun flushSeek() {
        if (seekPrevMs >= 0) {
            seekSentAt = SystemClock.elapsedRealtime()
            core?.controller?.seekTo(seekPrevMs, 0L)
        }
    }

    private fun updateNextCard(next: QueueItem?) {
        if (next == null) {
            if (nextCard.visibility != View.GONE) nextCard.visibility = View.GONE
            return
        }
        if (next.videoId != nextCardId) {
            nextCardId = next.videoId
            Img.load(nextCardImg, next.thumbnailUrl)
        }
        nextCardTitle.text = next.title
        if (nextCard.visibility != View.VISIBLE) {
            nextCard.alpha = 0f
            nextCard.translationX = p(56).toFloat()
            nextCard.visibility = View.VISIBLE
            nextCard.animate().alpha(1f).translationX(0f).setDuration(400).start()
        }
    }

    /** Con <= 20 giay la het bai (va co bai ke tiep trong hang doi): hien chu chay "Bai tiep theo: ..." + thumbnail goc phai duoi. */
    private fun updateNextBanner(c: Core, pg: LongArray) {
        val st = lastUi.state
        val remain = pg[1] - pg[0]
        val next = c.controller.peekNextItem()
        val show = (st == PState.PLAYING || st == PState.PAUSED) && next != null &&
            pg[1] > 40_000L && remain in 1L..20_000L
        updateNextCard(if (show) next else null)
        if (!show) {
            if (nextBar.visibility != View.GONE) {
                nextAnim?.cancel(); nextAnim = null
                nextBar.visibility = View.GONE
                nextShownText = ""
            }
            return
        }
        val text = "♪  Bài tiếp theo: ${next!!.title}" + (if (next.channel.isNotBlank()) "  ·  ${next.channel}" else "")
        if (text == nextShownText && nextBar.visibility == View.VISIBLE) return
        nextShownText = text
        nextTv.text = text
        val tw = nextTv.paint.measureText(text) + p(60)
        nextTv.layoutParams = FrameLayout.LayoutParams(tw.toInt(), -1)
        nextBar.visibility = View.VISIBLE
        nextAnim?.cancel()
        val sw = (if (root.width > 0) root.width else p(1920)).toFloat()
        val dist = sw + tw
        nextAnim = android.animation.ValueAnimator.ofFloat(sw, -tw).apply {
            duration = (dist / p(95) * 1000f).toLong().coerceAtLeast(8000L) // ~95 "dp-chuan"/giay (cham)
            interpolator = android.view.animation.LinearInterpolator()
            repeatCount = android.animation.ValueAnimator.INFINITE
            addUpdateListener { nextTv.translationX = it.animatedValue as Float }
            start()
        }
    }

    /**
     * Tu phong to sau N giay (Cai dat) khong bam phim remote TV; N = 0 la tat.
     * 5 giay cuoi hien so dem nguoc 5 -> 0 o giua video nho.
     */
    private fun autoFullscreenCheck(c: Core) {
        val fsSec = fsSecOf(c.settings)
        val eligible = fsSec > 0 && !fullscreen && lastUi.state == PState.PLAYING && dialogs == 0 && !searchEt.hasFocus() &&
            !(ytMode && !ytWatching)
        if (!eligible) {
            if (countdownTv.visibility != View.GONE) countdownTv.visibility = View.GONE
            return
        }
        val remain = fsSec * 1000L - (SystemClock.elapsedRealtime() - lastControlAt)
        if (remain < -300L) {
            countdownTv.visibility = View.GONE
            enterFullscreen()
        } else if (remain <= 5000L) {
            val n = maxOf(0L, (remain + 999L) / 1000L).toInt()
            if (countdownTv.text.toString() != n.toString()) countdownTv.text = n.toString()
            if (countdownTv.visibility != View.VISIBLE) countdownTv.visibility = View.VISIBLE
        } else if (countdownTv.visibility != View.GONE) countdownTv.visibility = View.GONE
    }

    /** F5 cho che do Nhac / YouTube: nap lai mang, phat lai bai dang ket, tai lai trang dang xem. */
    private fun netRefresh(auto: Boolean) {
        try { updateNet() } catch (e: Throwable) { }
        val c = core ?: return
        try { c.ip.value = Lan.find(applicationContext) } catch (e: Throwable) { }
        c.controller.recoverNetwork(auto)
        if (ytMode && !ytWatching && (!auto || netBanner.lastDownMs >= 10_000L)) {
            try { HomeFeed.clearCache(c.settings.sp) } catch (e: Throwable) { }
            try { ytOpenTab(ytTab) } catch (e: Throwable) { }
        }
    }

    private fun updateNet() {
        var text = "Offline"
        var icon = "wifi"
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    text = "Mạng LAN"
                    icon = "lan"
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    val wi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.connectionInfo
                    val f = wi?.frequency ?: 0
                    val sp = wi?.linkSpeed ?: 0
                    val band = when {
                        f >= 5900 -> "6GHz"
                        f >= 4900 -> "5GHz"
                        f > 0 -> "2.4GHz"
                        else -> "Wi-Fi"
                    }
                    text = if (sp > 0) "$band · ${sp}Mbps" else band
                } else text = "Có mạng"
            }
        } catch (e: Exception) {
        }
        wifiText.text = text
        wifiIcon.set(icon)
    }

    private fun makeQr(text: String, size: Int): Bitmap {
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.MARGIN to 0,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1, hints)
        val n = m.width
        val quiet = 4
        val total = n + quiet * 2
        val k = maxOf(1, size / total)
        val side = total * k
        val px = IntArray(side * side) { Color.WHITE }
        for (y in 0 until n) for (x in 0 until n) {
            if (m.get(x, y)) {
                val ox = (x + quiet) * k
                val oy = (y + quiet) * k
                for (dy in 0 until k) {
                    val row = (oy + dy) * side + ox
                    for (dx in 0 until k) px[row + dx] = Color.BLACK
                }
            }
        }
        return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888)
    }




    private fun updateQr(c: Core) {
        val ip = c.ip.value
        portPill.text = "CỔNG ${c.port}"
        if (ip == null) {
            qrImg.visibility = View.INVISIBLE
            qrCap.text = "Hãy kết nối Wi-Fi để dùng mã QR"
            qrUrl.text = ""
            lastQrUrl = null
            return
        }
        qrImg.visibility = View.VISIBLE
        qrCap.text = "Mở camera quét để điều khiển"
        val url = "http://$ip:${c.port}/?token=${c.settings.token}"
        if (url != lastQrUrl) {
            lastQrUrl = url
            qrImg.setImageBitmap(makeQr(url, 600))
            qrUrl.text = "http://$ip:${c.port}"
        }
    }

    private fun showVolume(v: Int) {
        volText.text = "Âm lượng: $v%"
        volBar.progress = v
        volSlider.frac = v / 100f
        volBox.visibility = View.VISIBLE
        volBox.removeCallbacks(volHide)
        volBox.postDelayed(volHide, 1800)
    }

    // ------------------------------------------------------------------ voice / ime

    private fun updateSearchRing() {
        val f = editBox.hasFocus() || searchEt.hasFocus()
        searchField.background = if (f) box(FOCUS_CARD, 36, maxOf(p(8), 5), RING) else box(PANEL2, 36, 3, RED)
    }

    /** OK tren o tim kiem: bat che do go chu + hien ban phim. */
    private fun startEditing() {
        searchEt.isFocusable = true
        searchEt.isFocusableInTouchMode = true
        editBox.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        searchEt.requestFocus()
        searchEt.setSelection(searchEt.text.length)
        searchEt.post {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(searchEt, 0)
        }
        onSearchTyped(searchEt.text.toString())
    }

    /** Dong ban phim, tra o tim kiem ve trang thai "chi chon" (remote di chuyen sang nut khac duoc ngay). */
    private fun stopEditing(refocus: Boolean) {
        hideIme()
        val had = searchEt.hasFocus()
        searchEt.isFocusable = false
        searchEt.isFocusableInTouchMode = false
        editBox.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if (refocus || had) editBox.requestFocus()
        updateSearchRing()
    }

    private fun hideIme() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(searchEt.windowToken, 0)
    }

    private fun startVoice() {
        // Chu dong tam dung video khi tim bang giong noi roi chac chan phat lai khi xong
        val c = core
        voiceWasPlaying = c != null && lastUi.state == PState.PLAYING
        if (voiceWasPlaying) c?.controller?.pause()
        try {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Nói tên bài hát hoặc ca sĩ…")
            startActivityForResult(i, REQ_VOICE)
        } catch (e: Exception) {
            toast("TV này chưa hỗ trợ tìm bằng giọng nói")
            resumeAfterVoice()
        }
    }

    /** Phat lai video sau giong noi: thu nhieu lan vi he thong co the con dang giu audio/man hinh. */
    private fun resumeAfterVoice() {
        if (!voiceWasPlaying) return
        voiceWasPlaying = false
        scope.launch {
            for (d in longArrayOf(0, 400, 1200, 2500)) {
                delay(d)
                core?.controller?.forceResume()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_TAKEOUT) {
            resumeAfterVoice()
            val u = data?.data
            if (resultCode == RESULT_OK && u != null) importTakeoutUri(u)
            return
        }
        if (requestCode == REQ_PICK_FILES || requestCode == REQ_PICK_PLAY || requestCode == REQ_PICK_TREE) {
            resumeAfterVoice()
            if (resultCode == RESULT_OK && data != null) handlePick(requestCode, data)
            return
        }
        if (requestCode == REQ_VOICE) resumeAfterVoice()
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK) {
            val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                searchEt.setText(t)
                doTvSearch(t)
            }
        }
    }

    // ------------------------------------------------------------------ dialogs

    // ------------------------------------------------------------------ cac hop thoai moi (Danh Muc, QR, Dan Link, Tai xuong, Thu vien)

    private fun buildQrCardOnce() {
        qrCard = buildQrCard()
    }

    private fun showSheet(content: View, widthDp: Int): AlertDialog {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(p(28), p(24), p(28), p(22))
        wrap.addView(content, lin(-1, -2))
        val d = track(AlertDialog.Builder(this).setView(wrap))
        d.window?.setBackgroundDrawable(box(PANEL, 28, 2, BORDER))
        d.window?.setLayout(p(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT)
        d.window?.setGravity(Gravity.CENTER)
        return d
    }

    private fun sheetBtn(text: String, red: Boolean, onClick: () -> Unit): TextView {
        val b = lbl(text, 22, if (red) Color.WHITE else TXT, true)
        b.gravity = Gravity.CENTER
        focusable(
            b,
            if (red) box(RED, 20) else box(BTN, 20, 2, BTN_BORDER),
            box(if (red) RED else FOCUS2, 20, 3, CYAN)
        )
        b.setOnClickListener { onClick() }
        return b
    }

    /** Nut vuong chi co icon (dung trong cac danh sach: phat ngay, them hang doi, yeu thich, xoa...). */
    private fun iconBtn(icon: String, red: Boolean, tint: Int, desc: String, onClick: () -> Unit): FrameLayout {
        val b = FrameLayout(this)
        focusable(
            b,
            if (red) box(RED, 14) else box(PANEL2, 14, 2, BORDER),
            box(if (red) RED else BTN2, 14, 3, CYAN)
        )
        b.addView(IconView(this, icon, tint), FrameLayout.LayoutParams(p(26), p(26), Gravity.CENTER))
        b.contentDescription = desc
        b.setOnClickListener { onClick() }
        return b
    }

    /** Nut tim yeu thich dung trong cac danh sach: hong = da yeu thich, xam = chua. Bam de them / bo (bo thi hoi xac nhan). */
    private fun heartIconBtn(h: SearchHit): FrameLayout {
        val b = iconBtn("heart", false, if (isFav(h.videoId)) PINK else MUTED, "Yêu thích") { }
        val ic = b.getChildAt(0) as IconView
        b.setOnClickListener {
            if (isFav(h.videoId)) {
                confirmDanger("BỎ YÊU THÍCH VIDEO?", h.title, "Video sẽ bị xoá khỏi tab Video trong Yêu thích.", "BỎ YÊU THÍCH") {
                    removeFav(h)
                    ic.set("heart", MUTED)
                }
            } else {
                addFav(h)
                ic.set("heart", PINK)
            }
        }
        return b
    }

    private fun showQr() {
        (qrCard.parent as? ViewGroup)?.removeView(qrCard)
        val c = core
        if (c != null) updateQr(c)
        showSheet(qrCard, 480)
    }

    /** Menu cua mot bai (giu OK / MENU tren the bai). */
    private fun showCardMenu(h: SearchHit) {
        if (h.videoId.startsWith("local:")) { addHit(h, false); return }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(h.title, 22, MUTED, false, 2), lin(-1, -2, b = 14))
        var dlg: AlertDialog? = null
        fun item(text: String, red: Boolean = false, act: () -> Unit) {
            val b = sheetBtn(text, red) { dlg?.dismiss(); act() }
            body.addView(b, lin(-1, p(56), t = 10))
        }
        val fav = isFav(h.videoId)
        item(if (fav) "💔  Xoá khỏi Yêu thích" else "❤  Thêm Yêu thích") {
            if (!fav) addFav(h)
            else confirmDanger("BỎ YÊU THÍCH VIDEO?", h.title, "Video sẽ bị xoá khỏi tab Video trong Yêu thích.", "BỎ YÊU THÍCH") { removeFav(h) }
        }
        item("⬇  Tải nhạc") { downloadHit(h) }
        item("▶  Phát ngay", true) { playNowItem(h.videoId, h.title, h.channel, h.durationSec) }
        if (h.kind != "playlist") {
            item("📺  Phát kênh này (liên tục)") { playChannelLoop(h) }
            item("🔀  Phát ngẫu nhiên") { if (ytMode) ytStartRandom(h) else { val c = core; if (c != null) { stopChannelLoop(); val l = listOf(h) + buildMixList().filter { it.videoId != h.videoId }; c.controller.replaceAndPlay(l, "TV") } } }
        }
        item("＋  Thêm vào hàng đợi") { addHit(h, false) }
        if (ytMode) {
            item("🎯  Giống video này") { ytRunSearch("rel:" + h.videoId) }
            if (h.channel.isNotBlank() && h.kind != "playlist") {
                val pn = pinOf(h.channel)
                item(if (pn == null) "📌  Ghim kênh này" else "📌  Bỏ ghim kênh này") { if (pn == null) addPin(h) else removePin(pn) }
            }
        } else item("🎯  Bài giống bài này") { openRelated(h) }
        item("📺  Xem video kênh này") { openChannel(h) }
        item("🚫  Đừng gợi ý bài kiểu này") { showBlockMenu(h) }
        if (h.channel.isNotBlank() && h.kind != "playlist") {
            val fc = isFavChannel(h.channel)
            item(if (fc) "🔕  Huỷ đăng ký kênh" else "🔔  Đăng ký kênh") {
                if (!fc) addFavChannel(h)
                else confirmDanger("HUỶ ĐĂNG KÝ KÊNH?", h.channel, "Kênh sẽ bị xoá khỏi tab Đăng ký trong Yêu thích.", "HUỶ ĐĂNG KÝ") { removeFavChannel(h.channel) }
            }
        }
        dlg = showSheet(body, 560)
        (body.getChildAt(1) as? View)?.post { body.getChildAt(1).requestFocus() }
    }

    /** "Ít bài như này": Radio (Bài giống), Gợi ý cho bạn, Bài mới từ kênh và Mix sẽ tránh kênh hoặc bài này. */
    private fun showBlockMenu(h: SearchHit) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (h.channel.isNotBlank()) {
            items.add(Pair("🚫  Tránh cả kênh “${h.channel.take(30)}”") {
                Blocked.blockChannel(h.channel)
                afterBlock("kênh “${h.channel.take(30)}”")
            })
        }
        items.add(Pair("🚫  Chỉ tránh bài này") {
            Blocked.blockVideo(h.videoId, h.title)
            afterBlock("bài này")
        })
        items.add(Pair("↩  Thôi, giữ nguyên") {})
        menuSheet("Radio và Gợi ý sẽ không đưa ra nữa:\n${h.title}", items)
    }

    private fun afterBlock(what: String) {
        val c = core ?: return
        HomeFeed.clearCache(c.settings.sp)
        toast("Đã tránh $what trong Radio và Gợi ý (bỏ chặn: Trang chủ → Danh sách tránh)")
        if (homeMode) renderHome()
    }

    private fun showBlockedList() {
        val c = core ?: return
        val items = Blocked.all()
        if (items.isEmpty()) {
            toast("Chưa tránh bài hay kênh nào")
            return
        }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("Radio và Gợi ý đang tránh · OK để bỏ chặn", 22, MUTED, false, 2), lin(-1, -2, b = 12))
        val sv = ScrollView(this)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        var dlg: AlertDialog? = null
        for (b in items) {
            val tx = (if (b.type == "ch") "📺  Kênh: " else "🎵  Bài: ") + b.label.take(36) + "  ·  bỏ chặn"
            list.addView(sheetBtn(tx, false) {
                Blocked.remove(b)
                HomeFeed.clearCache(c.settings.sp)
                dlg?.dismiss()
                if (homeMode) renderHome()
                if (Blocked.all().isNotEmpty()) showBlockedList()
            }, lin(-1, p(56), t = 8))
        }
        sv.addView(list, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(minOf(items.size * 64, 520))))
        dlg = showSheet(body, 600)
        list.getChildAt(0)?.post { list.getChildAt(0).requestFocus() }
    }

    private fun showCatMenu() {
        (catBox.parent as? ViewGroup)?.removeView(catBox)
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        val add = LinearLayout(this)
        add.orientation = LinearLayout.HORIZONTAL
        add.gravity = Gravity.CENTER
        val dashed = GradientDrawable()
        dashed.setColor(Color.TRANSPARENT)
        dashed.cornerRadius = p(22).toFloat()
        dashed.setStroke(maxOf(1, p(2)), BORDER, p(8).toFloat(), p(6).toFloat())
        focusable(add, dashed, box(FOCUS, 22, 3, CYAN))
        add.addView(IconView(this, "plus", TXT), lin(p(26), p(26)))
        add.addView(lbl("Tạo Thể Loại Mới", 22, TXT), lin(-2, -2, l = 10))
        add.setOnClickListener {
            catDialog?.dismiss()
            createCategoryDialog()
        }
        val kRow = LinearLayout(this)
        kRow.orientation = LinearLayout.HORIZONTAL
        kRow.gravity = Gravity.CENTER_VERTICAL
        kRow.setPadding(p(18), 0, p(18), 0)
        focusable(kRow, box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
        kRow.addView(IconView(this, "karaoke", TXT), lin(p(30), p(30)))
        kRow.addView(lbl("Karaoke", 22, TXT, true), lin(0, -2, 1f, l = 12))
        val kPill = lbl(if (karaokeOn) "BẬT" else "TẮT", 18, if (karaokeOn) Color.WHITE else MUTED, true)
        kPill.background = box(if (karaokeOn) RED else PANEL, 16, 2, if (karaokeOn) RED else BORDER)
        kPill.setPadding(p(14), p(4), p(14), p(4))
        kRow.addView(kPill, lin(-2, -2))
        kRow.setOnClickListener {
            toggleKaraokeFromTv()
            val on = core?.controller?.karaoke?.value == true
            kPill.text = if (on) "BẬT" else "TẮT"
            kPill.setTextColor(if (on) Color.WHITE else MUTED)
            kPill.background = box(if (on) RED else PANEL, 16, 2, if (on) RED else BORDER)
        }
        body.addView(kRow, lin(-1, p(58)))
        body.addView(add, lin(-1, p(58), t = 10))
        body.addView(sectionLabel("DANH MỤC ÂM NHẠC"), lin(-1, -2, l = 8, t = 14, b = 8))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(catBox, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(430)))
        val d = showSheet(body, 560)
        catDialog = d
        // Bam LEN khi da het muc tren cung cua bang: dong bang va tra con tro ve nut Danh Muc (di xuong roi van len va ra ngoai duoc)
        d.setOnKeyListener { _, keyCode, ev ->
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP && ev.action == KeyEvent.ACTION_DOWN) {
                val f = d.currentFocus
                val up = f?.focusSearch(View.FOCUS_UP)
                if (f == null || up == null || up === f) {
                    d.dismiss()
                    catBtnView.requestFocus()
                    true
                } else false
            } else false
        }
        // Hien ngay duoi nut Danh Muc nhu menu tha xuong
        try {
            val loc = IntArray(2)
            catBtnView.getLocationOnScreen(loc)
            val w = d.window
            if (w != null) {
                val lp = w.attributes
                lp.gravity = Gravity.TOP or Gravity.START
                lp.x = (loc[0] + catBtnView.width - p(560)).coerceAtLeast(0)
                lp.y = loc[1] + catBtnView.height + p(8)
                lp.dimAmount = 0.35f
                w.attributes = lp
            }
        } catch (e: Exception) {
        }
        renderCats()
        val tgt = catBox.getChildAt(selCat.coerceAtLeast(0).coerceAtMost(maxOf(0, catBox.childCount - 1)))
        tgt?.requestFocus()
    }

    private fun showPasteLink() {
        val et = EditText(this)
        et.hint = "Dán link YouTube hoặc mã/link danh sách phát"
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.text?.toString()
            if (!t.isNullOrBlank() && (t.contains("youtu") || PlaylistLink.parse(t) != null)) et.setText(t)
        } catch (e: Exception) {
        }
        val d = track(
            AlertDialog.Builder(this)
                .setTitle("Dán link YouTube")
                .setView(et)
                .setPositiveButton("Thêm") { _, _ -> addFromLink(et.text.toString()) }
                .setNegativeButton("Hủy", null)
        )
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    // ---- Dong bo Yeu thich giua cac TV (ma dong bo 8 ky tu, luu tren Supabase) ----

    /** Sau khi Yeu thich trong bo nho bi thay doi (lay ve tu dam may / gop): nap lai + ve lai man hinh. */
    private fun afterFavsChanged() {
        val c = core ?: return
        favs.clear(); favs.addAll(Favs.load(c.settings.sp))
        favChannels.clear(); favChannels.addAll(FavChannels.load(c.settings.sp))
        loadPins()
        favPls.clear(); favPls.addAll(FavPlaylists.load(c.settings.sp))
        c.controller.bumpFavVersion()
        refreshHearts()
        lastQueueSig = ""
        refreshQueue()
        if (favMode) renderFavs(0, true)
        updateBackupInfo()
        if (ytMode && ::ytNavRow.isInitialized && ytOld()) ytBuildNav()
    }

    // ====================================================================== Profile (ho so) + Ma khoi phuc
    private lateinit var profileBtn: LinearLayout

    private fun profileIcon(idx: Int, sizeDp: Int): TextView {
        val ic = Profiles.ICONS[idx.coerceIn(0, Profiles.ICONS.size - 1)]
        val t = TextView(this)
        t.text = ic.first
        t.gravity = Gravity.CENTER
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, p(sizeDp) * 0.52f)
        t.background = ovalBg(ic.second, 0, 0)
        return t
    }

    private fun ovalBg(fill: Int, strokePx: Int, strokeColor: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(fill)
        if (strokePx > 0) g.setStroke(strokePx, strokeColor)
        return g
    }

    /** Nut Profile ben phai nut wifi: bieu tuong + ten (hoac "Tao profile" khi chua co). */
    private fun updateProfileBtn() {
        if (!::profileBtn.isInitialized) return
        profileBtn.removeAllViews()
        val pf = Profiles.active()
        val name: TextView
        if (pf != null) {
            profileBtn.addView(profileIcon(pf.icon, 40), lin(p(40), p(40)))
            name = lbl(pf.name, 20, TXT, true, 1)
        } else {
            val g = TextView(this)
            g.text = "👤"
            g.gravity = Gravity.CENTER
            g.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, p(40) * 0.52f)
            g.background = ovalBg(0xFF546E7A.toInt(), 0, 0)
            profileBtn.addView(g, lin(p(40), p(40)))
            name = lbl("User", 20, TXT, true, 1)
        }
        name.maxWidth = p(170)
        name.ellipsize = TextUtils.TruncateAt.END
        profileBtn.addView(name, lin(-2, -2, l = 10))
    }

    private fun buildProfileButton(): View {
        profileBtn = LinearLayout(this)
        profileBtn.orientation = LinearLayout.HORIZONTAL
        profileBtn.gravity = Gravity.CENTER_VERTICAL
        profileBtn.setPadding(p(8), p(8), p(18), p(8))
        focusable(profileBtn, box(PANEL, 28, 2, BORDER), box(FOCUS, 28, 3, CYAN))
        profileBtn.contentDescription = "Profile"
        profileBtn.setOnClickListener { showProfileMenu() }
        updateProfileBtn()
        return profileBtn
    }

    private fun inputField(hint: String, maxLen: Int): EditText {
        val et = EditText(this)
        et.hint = hint
        et.setHintTextColor(MUTED)
        et.setTextColor(TXT)
        et.sz(26)
        et.setSingleLine(true)
        et.filters = arrayOf(android.text.InputFilter.LengthFilter(maxLen))
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        et.background = box(PANEL2, 18, 2, BORDER)
        et.setPadding(p(18), p(10), p(18), p(10))
        et.setOnFocusChangeListener { _, f -> et.background = if (f) box(PANEL2, 18, maxOf(p(6), 4), RING) else box(PANEL2, 18, 2, BORDER) }
        return et
    }

    private fun anchorBelow(d: AlertDialog, anchor: View, widthDp: Int) {
        try {
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            val w = d.window
            if (w != null) {
                val lp = w.attributes
                lp.gravity = Gravity.TOP or Gravity.START
                lp.x = (loc[0] + anchor.width - p(widthDp)).coerceAtLeast(0)
                lp.y = loc[1] + anchor.height + p(8)
                lp.dimAmount = 0.35f
                w.attributes = lp
            }
        } catch (e: Exception) {
        }
    }

    private fun refreshAfterProfile() {
        updateProfileBtn()
        afterFavsChanged()
    }

    /** Bam nut Profile: chua co -> popup tao; da co -> xo xuong danh sach profile + nut tao moi + Dang nhap / Ma khoi phuc / Sua. */
    private fun showProfileMenu() {
        val list = Profiles.list()
        val act = Profiles.active()
        if (list.isEmpty()) { showProfileCreate(null); return }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(sectionLabel("CHỌN PROFILE"), lin(-1, -2, l = 8, b = 4))
        var dlg: AlertDialog? = null
        var focusRow: View? = null
        fun row(icon: View, label: String, on: Boolean, click: () -> Unit): View {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(14), 0, p(18), 0)
            focusable(r, if (on) box(0x33FF1744, 22, 2, RED) else box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
            r.addView(icon, lin(p(40), p(40)))
            r.addView(lbl(label, 22, TXT, true, 1), lin(0, -2, 1f, l = 14))
            if (on) r.addView(IconView(this, "check", RED), lin(p(28), p(28)))
            r.setOnClickListener { click() }
            return r
        }
        fun glyph(g: String): TextView {
            val t = lbl(g, 26, MUTED, true)
            t.gravity = Gravity.CENTER
            return t
        }
        val box1 = LinearLayout(this)
        box1.orientation = LinearLayout.VERTICAL
        for (pf in list) {
            val sel = act != null && pf.id == act.id
            val r = row(profileIcon(pf.icon, 40), pf.name, sel) { dlg?.dismiss(); if (!sel) switchProfile(pf) }
            box1.addView(r, lin(-1, p(64), t = 8))
            if (sel) focusRow = r
        }
        if (list.size > 6) {
            val sv = ScrollView(this)
            sv.addView(box1)
            body.addView(sv, lin(-1, p(400)))
        } else body.addView(box1, lin(-1, -2))
        val add = row(glyph("＋"), "Tạo tài khoản mới", false) { dlg?.dismiss(); showProfileCreate(null) }
        body.addView(add, lin(-1, p(64), t = 10))
        body.addView(row(glyph("🔑"), "Đăng nhập hồ sơ khác", false) { dlg?.dismiss(); showLogin() }, lin(-1, p(64), t = 8))
        body.addView(sectionLabel("PROFILE ĐANG DÙNG"), lin(-1, -2, l = 8, t = 14, b = 2))
        body.addView(row(glyph("☁"), "Mã khôi phục & đồng bộ", false) { dlg?.dismiss(); showSyncDialog() }, lin(-1, p(64), t = 8))
        if (CloudSync.code() != null) body.addView(row(glyph("🔒"), "Đổi mật khẩu", false) { dlg?.dismiss(); showChangePass() }, lin(-1, p(64), t = 8))
        body.addView(row(glyph("✎"), "Sửa tên / biểu tượng / xoá", false) { dlg?.dismiss(); act?.let { showProfileCreate(it) } }, lin(-1, p(64), t = 8))
        val d = showSheet(body, 520)
        dlg = d
        anchorBelow(d, profileBtn, 520)
        (focusRow ?: add).requestFocus()
    }

    /**
     * Thao tac doi profile (doi / tao / xoa): khoa ghi hang doi trong luc doi, xong thi BO HET hang doi cua tai khoan cu
     * va nap hang doi rieng cua tai khoan hien hanh. [changed] = ket qua cho biet profile that su da doi chua.
     */
    private suspend fun <T> profileSwitchOp(c: Core, changed: (T) -> Boolean, block: () -> T): T {
        c.controller.lockQueuePersist(true)
        val r = try {
            withContext(Dispatchers.IO) { CloudSync.exclusive { block() } }
        } catch (e: Throwable) {
            c.controller.lockQueuePersist(false)
            throw e
        }
        if (changed(r)) c.controller.reloadQueueForProfile() else c.controller.lockQueuePersist(false)
        return r
    }

    private fun switchProfile(pf: Profiles.Profile) {
        val c = core ?: return
        toast("Đang chuyển sang profile “${pf.name}”…")
        scope.launch {
            val ok = profileSwitchOp<Boolean>(c, { it }) { Profiles.switchTo(pf.id, c.settings.sp) }
            if (ok) recreate() else toast("Không đổi được profile (bộ nhớ TV có thể đã đầy)")
        }
    }

    /** Popup tao profile (edit = sua profile dang dung): ten + mat khau + 1 trong 10 bieu tuong. */
    private fun showProfileCreate(edit: Profiles.Profile?) {
        val c = core ?: return
        val cloud = CloudSync.configured
        var sel = edit?.icon ?: (Profiles.count() % Profiles.ICONS.size)
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(if (edit != null) "✎  Sửa profile" else "👤  Tạo tài khoản", 32, TXT, true, 1), lin(-1, -2))
        val hint = if (edit != null) "Đổi tên hoặc biểu tượng. Mật khẩu giữ nguyên."
        else "Mỗi profile có Yêu thích, Kênh đăng ký, Lịch sử nghe riêng." +
            (if (cloud) " Tên + mật khẩu dùng để đăng nhập lại ở TV khác (tên không được trùng ai). Mật khẩu chỉ để tránh trùng hồ sơ nên cứ đặt đơn giản." else "") +
            (if (Profiles.count() == 0) " Dữ liệu đang có trên TV sẽ thuộc về profile đầu tiên này (không mất gì)." else "")
        body.addView(lbl(hint, 20, MUTED, false, 6), lin(-1, -2, t = 8, b = 8))
        val etName = inputField("Gõ tên (VD: Ông Ba, Cô Lan, Phòng khách)", 20)
        etName.setText(edit?.name ?: "")
        body.addView(etName, lin(-1, p(60)))
        var etPass: EditText? = null
        if (cloud && edit == null) {
            etPass = inputField("Gõ mật khẩu (3–40 ký tự, đơn giản)", 40)
            body.addView(etPass, lin(-1, p(60), t = 10))
        }
        body.addView(lbl("CHỌN BIỂU TƯỢNG", 18, MUTED, true), lin(-1, -2, t = 14, b = 6))
        val cells = ArrayList<TextView>()
        fun paint() {
            for ((i, cell) in cells.withIndex()) {
                val col = Profiles.ICONS[i].second
                focusable(cell, ovalBg(col, if (i == sel) p(5) else 0, Color.WHITE), ovalBg(col, p(5), CYAN))
            }
        }
        for (r in 0 until 2) {
            val line = LinearLayout(this)
            line.orientation = LinearLayout.HORIZONTAL
            for (k in 0 until 5) {
                val i = r * 5 + k
                val cell = profileIcon(i, 72)
                cells.add(cell)
                cell.setOnClickListener { sel = i; paint() }
                line.addView(cell, lin(p(72), p(72), r = 14))
            }
            body.addView(line, lin(-2, -2, t = if (r == 0) 0 else 10))
        }
        paint()
        var dlg: AlertDialog? = null
        fun gap(v: View) = body.addView(v, lin(-1, p(56), t = 10))
        fun ok() {
            val nm = etName.text.toString().trim().replace(Regex("\\s+"), " ")
            if (nm.isEmpty() || (cloud && !CloudSync.validName(nm))) { toast("Hãy gõ tên profile (chữ hoặc số, tối đa 20 ký tự)"); return }
            val dup = Profiles.findByName(nm)
            if (dup != null && dup.id != edit?.id) { toast("Trên TV này đã có profile tên “$nm”"); return }
            if (edit != null) {
                val same = SyncCore.nkey(nm) == SyncCore.nkey(edit.name)
                val code = CloudSync.code()
                dlg?.dismiss()
                fun fin() { Profiles.update(edit.id, nm, sel); updateProfileBtn(); CloudSync.touch(); toast("Đã lưu profile “$nm”") }
                if (same || code == null) { fin(); return }
                toast("Đang đổi tên…")
                scope.launch {
                    val res = withContext(Dispatchers.IO) { try { CloudSync.acctRename(code, nm) to "" } catch (e: SyncException) { false to (e.message ?: "lỗi") } }
                    if (res.second.isNotEmpty()) toast("⚠ Không đổi được tên: ${res.second}")
                    else if (!res.first) toast("Tên “$nm” đã có người dùng, hãy chọn tên khác")
                    else fin()
                }
                return
            }
            val pass = etPass?.text?.toString() ?: ""
            dlg?.dismiss()
            fun created(code: String?) {
                scope.launch {
                    val r = profileSwitchOp<Profiles.Created?>(c, { it?.reload == true }) { Profiles.create(nm, sel, c.settings.sp) }
                    if (r == null) { toast("Không tạo được profile (bộ nhớ TV có thể đã đầy)"); return@launch }
                    if (r.reload) {
                        if (code != null) Profiles.setPendingJoin(code)
                        toast("Đã tạo profile “$nm”, đang chuyển sang…")
                        recreate()
                    } else {
                        updateProfileBtn()
                        toast("Đã tạo profile “$nm”")
                        if (code != null) syncRun("Đang bật đồng bộ…") {
                            CloudSync.startWith(code)
                            runOnUiThread { refreshAfterProfile() }
                            "✔ Đã bật đồng bộ cho “$nm”"
                        }
                    }
                }
            }
            if (!cloud) { created(null); return }
            toast("Đang tạo hồ sơ…")
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try { CloudSync.registerAccount(nm, pass) to "" } catch (e: SyncException) { null to (e.message ?: "lỗi") } catch (e: Exception) { null to "lỗi mạng" }
                }
                when {
                    res.second.isNotEmpty() -> toast("⚠ Không tạo được hồ sơ: ${res.second}")
                    res.first == null -> toast("Tên “$nm” đã có người dùng. Hãy chọn tên khác, hoặc bấm Đăng nhập nếu đó là hồ sơ của bạn")
                    else -> created(res.first)
                }
            }
        }
        val okBtn = sheetBtn(if (edit != null) "Lưu" else "Tạo tài khoản", true) { ok() }
        gap(okBtn)
        if (edit == null) {
            gap(sheetBtn("🔑  Đăng nhập (đã có hồ sơ)", false) { dlg?.dismiss(); showLogin() })
            if (Profiles.count() == 0) gap(sheetBtn("Nhập mã khôi phục", false) { dlg?.dismiss(); showRecoveryJoin() })
        } else {
            gap(sheetBtn("Xoá profile này", false) {
                dlg?.dismiss()
                confirmDanger(
                    "XOÁ PROFILE NÀY?", edit.name,
                    "Yêu thích, Kênh đăng ký, Lịch sử của profile này sẽ bị xoá khỏi TV này. Hồ sơ trên đám mây vẫn còn, đăng nhập lại bất cứ lúc nào để lấy về.", "XOÁ PROFILE"
                ) {
                    scope.launch {
                        profileSwitchOp<Unit>(c, { true }) { Profiles.remove(edit.id, c.settings.sp) }
                        toast("Đã xoá profile")
                        recreate()
                    }
                }
            })
        }
        gap(sheetBtn("Hủy", false) { dlg?.dismiss() })
        dlg = showSheet(body, 820)
        etName.post { etName.requestFocus() }
    }

    /** Vao hop ho so (tu dang nhap / ma khoi phuc): da co tren TV nay thi chuyen sang, chua co thi tao profile cung ten roi dong bo. */
    private fun enterAccount(name: String, code: String, icon: Int) {
        val c = core ?: return
        val ex = Profiles.findByName(name)
        val act = Profiles.active()
        scope.launch {
            if (ex != null) {
                if (act != null && act.id == ex.id) {
                    syncRun("Đang đồng bộ…") {
                        CloudSync.startWith(code)
                        runOnUiThread { refreshAfterProfile() }
                        "✔ Đã vào hồ sơ “${ex.name}” và đồng bộ"
                    }
                    return@launch
                }
                val ok = profileSwitchOp<Boolean>(c, { it }) { Profiles.switchTo(ex.id, c.settings.sp) }
                if (ok) { Profiles.setPendingJoin(code); toast("Đang chuyển sang hồ sơ “${ex.name}”…"); recreate() }
                else toast("Không đổi được profile (bộ nhớ TV có thể đã đầy)")
                return@launch
            }
            val r = profileSwitchOp<Profiles.Created?>(c, { it?.reload == true }) { Profiles.create(name, icon, c.settings.sp) }
            if (r == null) { toast("Không tạo được profile (bộ nhớ TV có thể đã đầy)"); return@launch }
            if (r.reload) { Profiles.setPendingJoin(code); toast("Đã tạo profile “$name”, đang chuyển sang…"); recreate(); return@launch }
            updateProfileBtn()
            syncRun("Đã tạo profile “$name”, đang đồng bộ…") {
                CloudSync.startWith(code)
                runOnUiThread { refreshAfterProfile() }
                "✔ Đã vào hồ sơ “$name” và đồng bộ"
            }
        }
    }

    /** Dang nhap bang ten + mat khau (TV cu hay TV moi deu duoc): vao dung ho so cua tai khoan do. */
    private fun showLogin() {
        if (!CloudSync.configured) { toast("Chưa cấu hình Supabase: điền URL và ANON KEY trong SyncConfig.kt rồi build lại app"); return }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🔑  Đăng nhập hồ sơ", 32, TXT, true, 1), lin(-1, -2))
        body.addView(lbl("Gõ tên và mật khẩu đã đặt khi tạo profile (ở TV này hoặc TV khác). Có mã khôi phục thì không cần tên và mật khẩu: dùng “Nhập mã khôi phục”.", 20, MUTED, false, 6), lin(-1, -2, t = 8, b = 8))
        val etName = inputField("Tên profile", 20)
        val etPass = inputField("Mật khẩu", 40)
        body.addView(etName, lin(-1, p(60)))
        body.addView(etPass, lin(-1, p(60), t = 10))
        var dlg: AlertDialog? = null
        body.addView(sheetBtn("Đăng nhập", true) {
            val nm = etName.text.toString().trim()
            val pw = etPass.text.toString()
            if (!CloudSync.validName(nm) || pw.isEmpty()) { toast("Hãy gõ cả tên và mật khẩu"); return@sheetBtn }
            dlg?.dismiss()
            toast("Đang đăng nhập…")
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try {
                        val acc = CloudSync.acctLogin(nm, pw)
                        val icon = if (acc != null) CloudSync.peek(acc.second)?.icon ?: 0 else 0
                        Triple(acc, icon, "")
                    } catch (e: SyncException) { Triple(null, 0, e.message ?: "lỗi") } catch (e: Exception) { Triple(null, 0, "lỗi mạng") }
                }
                val acc = res.first
                when {
                    res.third.isNotEmpty() -> toast("⚠ Không đăng nhập được: ${res.third}")
                    acc == null -> toast("Sai tên hoặc mật khẩu, thử lại")
                    else -> enterAccount(acc.first, acc.second, res.second)
                }
            }
        }, lin(-1, p(56), t = 14))
        body.addView(sheetBtn("Hủy", false) { dlg?.dismiss() }, lin(-1, p(56), t = 10))
        dlg = showSheet(body, 780)
        etName.post { etName.requestFocus() }
    }

    /** Nhap ma khoi phuc tu TV khac: TU DONG vao ho so cua ma do (khong can ten + mat khau). */
    private fun showRecoveryJoin() {
        if (!CloudSync.configured) { toast("Chưa cấu hình Supabase: điền URL và ANON KEY trong SyncConfig.kt rồi build lại app"); return }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🔑  Nhập mã khôi phục", 32, TXT, true, 1), lin(-1, -2))
        body.addView(lbl("Gõ mã khôi phục đang hiện trên TV khác (không cần dấu gạch, chữ hoa/thường đều được). Mã đúng là tự vào hồ sơ đó, không cần tên và mật khẩu.", 20, MUTED, false, 6), lin(-1, -2, t = 8, b = 8))
        val et = inputField("VD: ABCD-EFGH", 24)
        et.inputType = et.inputType or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        body.addView(et, lin(-1, p(60)))
        var dlg: AlertDialog? = null
        body.addView(sheetBtn("Vào hồ sơ", true) {
            val cc = CloudSync.cleanCode(et.text.toString())
            if (cc == null) { toast("Mã gồm 6–20 ký tự chữ hoặc số, kiểm tra lại"); return@sheetBtn }
            dlg?.dismiss()
            toast("Đang kiểm tra mã…")
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try { CloudSync.peek(cc) to "" } catch (e: SyncException) { null to (e.message ?: "lỗi") } catch (e: Exception) { null to "lỗi mạng" }
                }
                when {
                    res.second.isNotEmpty() -> toast("⚠ Không kiểm tra được mã: ${res.second}")
                    res.first == null -> toast("Mã này không tồn tại, kiểm tra lại")
                    else -> enterAccount(res.first!!.name.ifEmpty { "Profile ${Profiles.count() + 1}" }, res.first!!.code, res.first!!.icon)
                }
            }
        }, lin(-1, p(56), t = 14))
        body.addView(sheetBtn("Hủy", false) { dlg?.dismiss() }, lin(-1, p(56), t = 10))
        dlg = showSheet(body, 780)
        et.post { et.requestFocus() }
    }

    private fun fmtSyncSec(sec: Int) = if (sec < 60) "$sec giây" else "${sec / 60} phút"

    /** Tuy chinh ma khoi phuc: doi THAT ma tren may chu (ma moi nhap o TV nao cung vao duoc), ma cu van tu chuyen theo. */
    private fun showCustomCode() {
        val cur = CloudSync.code() ?: return
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("✏  Tuỳ chỉnh mã khôi phục", 32, TXT, true, 1), lin(-1, -2))
        body.addView(lbl("Mã hiện tại:", 20, MUTED, false, 1), lin(-1, -2, t = 8))
        body.addView(lbl(CloudSync.pretty(cur), if (cur.length > 12) 34 else 44, CYAN, true, 1), lin(-1, -2, t = 2, b = 6))
        body.addView(
            lbl("Gõ mã mới dễ nhớ: 6–20 ký tự chữ hoặc số, không dấu (VD: NHACCUABA). Đổi xong, nhập mã mới ở TV nào cũng vào đúng hồ sơ này. TV khác đang dùng mã cũ sẽ tự chuyển sang mã mới ở lần đồng bộ kế tiếp.", 20, MUTED, false, 6),
            lin(-1, -2, b = 8)
        )
        val et = inputField("Mã mới, VD: NHACCUABA", 24)
        et.inputType = et.inputType or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        body.addView(et, lin(-1, p(60)))
        var dlg: AlertDialog? = null
        body.addView(sheetBtn("Đổi mã", true) {
            val nc = CloudSync.cleanCode(et.text.toString())
            if (nc == null) { toast("Mã gồm 6–20 ký tự chữ hoặc số, không dấu"); return@sheetBtn }
            if (nc == cur) { toast("Đây đang là mã hiện tại của bạn"); return@sheetBtn }
            dlg?.dismiss()
            syncRun("Đang đổi mã…") {
                val real = CloudSync.renameCode(nc)
                runOnUiThread { showSyncDialog() }
                "✔ Đã đổi mã. Mã mới: ${CloudSync.pretty(real)}"
            }
        }, lin(-1, p(56), t = 14))
        body.addView(sheetBtn("Hủy", false) { dlg?.dismiss(); showSyncDialog() }, lin(-1, p(56), t = 10))
        dlg = showSheet(body, 780)
        et.post { et.requestFocus() }
    }

    /** Doi mat khau cua ho so dang dung (TV da dang nhap). */
    private fun showChangePass() {
        val code = CloudSync.code() ?: return
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🔒  Đổi mật khẩu", 32, TXT, true, 1), lin(-1, -2))
        body.addView(lbl("Gõ mật khẩu mới (3–40 ký tự, đơn giản). Từ nay đăng nhập ở TV khác bằng mật khẩu mới.", 20, MUTED, false, 4), lin(-1, -2, t = 8, b = 8))
        val et = inputField("Mật khẩu mới", 40)
        body.addView(et, lin(-1, p(60)))
        var dlg: AlertDialog? = null
        body.addView(sheetBtn("Đổi mật khẩu", true) {
            val pw = et.text.toString()
            if (pw.length < 3) { toast("Mật khẩu cần ít nhất 3 ký tự"); return@sheetBtn }
            dlg?.dismiss()
            syncRun("Đang đổi mật khẩu…") { if (CloudSync.acctSetPass(code, pw)) "✔ Đã đổi mật khẩu" else "⚠ Không đổi được mật khẩu" }
        }, lin(-1, p(56), t = 14))
        body.addView(sheetBtn("Hủy", false) { dlg?.dismiss() }, lin(-1, p(56), t = 10))
        dlg = showSheet(body, 780)
        et.post { et.requestFocus() }
    }

    /** Bat dong bo cho profile chua co ho so tren may chu: dat mat khau -> tao ho so + ma khoi phuc. */
    private fun showEnableCloud(pf: Profiles.Profile) {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("☁  Đặt mật khẩu cho “${pf.name}”", 30, TXT, true, 2), lin(-1, -2))
        body.addView(lbl("Mật khẩu đơn giản 3–40 ký tự, dùng khi đăng nhập hồ sơ này ở TV khác.", 20, MUTED, false, 4), lin(-1, -2, t = 8, b = 8))
        val et = inputField("Gõ mật khẩu", 40)
        body.addView(et, lin(-1, p(60)))
        var dlg: AlertDialog? = null
        body.addView(sheetBtn("Bật đồng bộ", true) {
            val pw = et.text.toString()
            dlg?.dismiss()
            syncRun("Đang bật đồng bộ…") {
                val code = CloudSync.registerAccount(pf.name, pw)
                if (code == null) "⚠ Tên “${pf.name}” đã có người dùng. Hãy đổi tên profile (Sửa) hoặc Đăng nhập nếu đó là hồ sơ của bạn"
                else {
                    CloudSync.startWith(code)
                    runOnUiThread { refreshAfterProfile() }
                    "✔ Đã bật đồng bộ. Mã khôi phục: ${CloudSync.pretty(code)}"
                }
            }
        }, lin(-1, p(56), t = 14))
        body.addView(sheetBtn("Hủy", false) { dlg?.dismiss() }, lin(-1, p(56), t = 10))
        dlg = showSheet(body, 780)
        et.post { et.requestFocus() }
    }

    /** Chay [work] o luong nen; loi mang/may chu -> toast. */
    private fun syncRun(busy: String, work: () -> String) {
        toast(busy)
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try { work() } catch (e: SyncException) { "⚠ " + (e.message ?: "Lỗi đồng bộ") } catch (e: Exception) { "⚠ Lỗi đồng bộ" }
            }
            toast(msg)
        }
    }

    private fun syncSummary(): String = core?.let { CloudSync.summary(it.settings.sp) } ?: ""

    /** Ma khoi phuc + dong bo cua profile dang dung. */
    private var syncDlgRef: AlertDialog? = null

    private fun showSyncDialog() {
        val c = core ?: return
        val sp = c.settings.sp
        val pf = Profiles.active()
        if (pf == null) { showProfileCreate(null); return }
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("☁  Mã khôi phục · ${pf.name}", 30, TXT, true, 2), lin(-1, -2))
        var dlg: AlertDialog? = null
        fun gap(v: View) = body.addView(v, lin(-1, p(56), t = 10))
        fun btn(text: String, red: Boolean = false, act: () -> Unit) = gap(sheetBtn(text, red) { act() })
        val cancel = sheetBtn("Đóng", false) { dlg?.dismiss() }
        if (!CloudSync.configured) {
            body.addView(
                lbl("Chưa cấu hình Supabase. Điền SUPABASE URL và ANON KEY trong file SyncConfig.kt (và chạy supabase_sync.sql trên Supabase) rồi build lại app.", 21, MUTED, false, 6),
                lin(-1, -2, t = 10, b = 6)
            )
            gap(cancel)
            dlg = showSheet(body, 760)
            cancel.post { cancel.requestFocus() }
            return
        }
        val code = CloudSync.code()
        var first: View? = null
        if (code == null) {
            body.addView(
                lbl("Profile này chưa bật đồng bộ. Đặt mật khẩu để bật: dữ liệu được lưu trên đám mây và đăng nhập lại được ở TV khác.", 21, MUTED, false, 6),
                lin(-1, -2, t = 8, b = 6)
            )
            val en = sheetBtn("🔒  Đặt mật khẩu & bật đồng bộ", true) { dlg?.dismiss(); showEnableCloud(pf) }
            gap(en); first = en
            btn("🔑  Nhập mã khôi phục từ TV khác") { dlg?.dismiss(); showRecoveryJoin() }
        } else {
            body.addView(lbl("Mã khôi phục của hồ sơ này (nhập ở TV khác là tự vào, không cần tên và mật khẩu):", 20, MUTED, false, 3), lin(-1, -2, t = 8))
            body.addView(lbl(CloudSync.pretty(code), if (code.length > 12) 36 else 54, CYAN, true, 1), lin(-1, -2, t = 2, b = 6))
            body.addView(lbl("Tự động đồng bộ mỗi ${fmtSyncSec(c.settings.syncSec)} (đổi trong Cài đặt).", 18, MUTED, false, 2), lin(-1, -2, b = 4))
            if (CloudSync.lastError.isNotEmpty()) body.addView(lbl("⚠ Lần đồng bộ gần nhất lỗi: ${CloudSync.lastError}", 20, MUTED, false, 3), lin(-1, -2, b = 4))
            val merge = sheetBtn("🔄  Đồng bộ ngay (gộp 2 chiều, không mất gì)", true) {
                dlg?.dismiss()
                syncRun("Đang đồng bộ…") {
                    CloudSync.syncNow()
                    runOnUiThread { afterFavsChanged() }
                    "☁ Đã đồng bộ: ${syncSummary()}"
                }
            }
            gap(merge); first = merge
            btn("⬆  Đẩy lên (TV này ghi đè đám mây)") {
                dlg?.dismiss()
                syncRun("Đang đẩy lên…") {
                    CloudSync.forcePush()
                    "☁ Đã đẩy lên: ${syncSummary()}"
                }
            }
            btn("⬇  Lấy về (đám mây ghi đè TV này)") {
                dlg?.dismiss()
                confirmDanger(
                    "LẤY DỮ LIỆU TỪ ĐÁM MÂY?", "Mã ${CloudSync.pretty(code)}",
                    "Yêu thích, kênh đăng ký, danh sách phát và lịch sử của profile này trên TV này sẽ bị thay bằng bản trên đám mây. App tự Sao lưu Yêu thích hiện tại trước, có thể Khôi phục trong Backup Center.", "LẤY VỀ"
                ) {
                    syncRun("Đang lấy về…") {
                        FavBackup.create(this@MainActivity, sp)
                        CloudSync.forcePull()
                        runOnUiThread { afterFavsChanged() }
                        "☁ Đã lấy về: ${syncSummary()}"
                    }
                }
            }
            btn("✏  Tuỳ chỉnh mã (đổi tên mã cho dễ nhớ)") { dlg?.dismiss(); showCustomCode() }
            btn("🔑  Nhập mã khôi phục khác") { dlg?.dismiss(); showRecoveryJoin() }
            btn("🚪  Tắt đồng bộ trên TV này") {
                dlg?.dismiss()
                CloudSync.leave()
                toast("Đã tắt đồng bộ (hồ sơ trên đám mây vẫn còn)")
            }
        }
        gap(cancel)
        dlg = showSheet(body, 760)
        syncDlgRef = dlg
        (first ?: cancel).post { (first ?: cancel).requestFocus() }
        if (code != null) scope.launch(Dispatchers.IO) { try { CloudSync.syncNow() } catch (e: Exception) { } }   // mo man hinh nay la kiem tra ngay ma co bi doi o TV khac khong
    }

    /**
     * Nut "Dán link playlist" o trang Yêu thích. Link playlist rất dài, gõ bằng phím TV rất lâu, nên có 3 đường:
     *  1) Dán từ clipboard (tự điền nếu trong clipboard của TV đã có link) / app "Google TV" trên điện thoại gõ hộ.
     *  2) QR ngay trong hộp thoại: điện thoại quét -> remote mở sẵn ô dán link (go=favpl) -> TV tự nhận.
     *  3) Chỉ cần mã sau "list=" (hoặc cả link, app tự tách mã).
     */
    private fun showFavPlaylistLink() {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("🔗  Thêm danh sách phát vào Yêu thích", 30, TXT, true, 2), lin(-1, -2))
        // Quét QR bằng điện thoại -> remote mở sẵn ô dán link playlist (không phải gõ gì trên TV)
        val c0 = core
        val ip0 = c0?.ip?.value
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        if (c0 != null && ip0 != null) {
            val img = ImageView(this)
            img.setImageBitmap(makeQr("http://$ip0:${c0.port}/?token=${c0.settings.token}&go=favpl", 420))
            top.addView(img, lin(p(200), p(200), r = 20))
        }
        top.addView(
            lbl(
                if (ip0 != null) "CÁCH NHANH NHẤT, KHÔNG PHẢI GÕ:\n1. Quét mã QR bằng camera điện thoại\n2. Dán link playlist vào ô vừa mở\n3. Bấm Thêm — TV tự nhận"
                else "TV chưa có Wi-Fi nên chưa dùng được điện thoại. Hãy kết nối Wi-Fi, hoặc dán link vào ô bên dưới.",
                22, TXT, false, 6
            ),
            lin(0, -2, 1f)
        )
        body.addView(top, lin(-1, -2, t = 10, b = 14))
        body.addView(lbl("Hoặc dán / gõ ở đây (link hay mã PL… đều được):", 18, MUTED, false, 1), lin(-1, -2, b = 6))
        val et = EditText(this)
        et.hint = "Dán link hoặc mã playlist (PL…)"
        et.setHintTextColor(MUTED)
        et.setTextColor(TXT)
        et.sz(22)
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        et.background = box(PANEL2, 18, 2, BORDER)
        et.setPadding(p(18), p(10), p(18), p(10))
        et.setOnFocusChangeListener { _, f -> et.background = if (f) box(PANEL2, 18, maxOf(p(6), 4), RING) else box(PANEL2, 18, 2, BORDER) }
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.text?.toString()
            if (!t.isNullOrBlank() && PlaylistLink.parse(t) != null) et.setText(t)
        } catch (e: Exception) {
        }
        body.addView(et, lin(-1, p(60)))
        var dlg: AlertDialog? = null
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val ok = sheetBtn("Thêm", true) {
            val q = et.text.toString().trim()
            if (PlaylistLink.parse(q) == null) toast("Chưa đúng link/mã danh sách phát YouTube")
            else { dlg?.dismiss(); addFavPlaylistFromLink(q) }
        }
        val cancel = sheetBtn("Hủy", false) { dlg?.dismiss() }
        row.addView(ok, lin(0, p(56), 1f, r = 10))
        row.addView(cancel, lin(0, p(56), 1f))
        val subBtn = sheetBtn("📺  Playlist từ kênh đăng ký", false) { dlg?.dismiss(); showSubPlaylistChannels() }
        body.addView(subBtn, lin(-1, p(56), t = 14))
        body.addView(row, lin(-1, -2, t = 10))
        dlg = showSheet(body, 760)
        // Focus vào "Hủy" để không tự bật bàn phím TV khi chưa cần
        cancel.post { cancel.requestFocus() }
    }

    /** Hop thoai cuon danh sach nut; [onPick] nhan (vi tri, nut bam). Tra ve dialog. */
    private fun scrollPickDialog(title: String, labels: List<String>, extra: View? = null, outBtns: MutableList<TextView>? = null, onPick: (Int, TextView) -> Unit): AlertDialog {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(title, 26, TXT, true, 2), lin(-1, -2, b = 10))
        if (extra != null) body.addView(extra, lin(-1, p(56), b = 6))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        var first: View? = extra
        labels.forEachIndexed { i, t ->
            val b = sheetBtn(t, false) { }
            b.gravity = Gravity.CENTER_VERTICAL
            b.setPadding(p(20), 0, p(20), 0)
            b.setSingleLine(true)
            b.ellipsize = TextUtils.TruncateAt.END
            b.setOnClickListener { onPick(i, b) }
            outBtns?.add(b)
            list.addView(b, lin(-1, p(56), t = 8))
            if (first == null) first = b
        }
        sv.addView(list, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, minOf(p(560), p(66) * labels.size + p(8))))
        val d = showSheet(body, 760)
        first?.post { first?.requestFocus() }
        return d
    }

    /** Dan link playlist > "Playlist tu kenh dang ky": chon kenh -> hien tat ca playlist cua kenh -> chon de luu vao Yeu thich. */
    private fun showSubPlaylistChannels() {
        val subs = subscriptionList()
        if (subs.isEmpty()) { toast("Chưa có kênh đăng ký — giữ OK trên video → Đăng ký kênh"); return }
        var dlg: AlertDialog? = null
        dlg = scrollPickDialog("Chọn kênh đăng ký", subs.map { "📺  " + it.name }) { i, _ ->
            dlg?.dismiss()
            loadChannelPlaylists(subs[i])
        }
    }

    private fun loadChannelPlaylists(se: SubEntry) {
        toast("Đang tải playlist của kênh “${se.name.take(30)}”…")
        scope.launch {
            val res: List<SearchHit>? = try {
                withContext(Dispatchers.IO) { SearchService.channelPlaylists(se.videoId, se.ucId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            when {
                res == null -> toast("Lỗi mạng, không tải được playlist của kênh")
                res.isEmpty() -> toast("Kênh “${se.name.take(30)}” không có playlist nào")
                else -> showChannelPlaylists(se, res)
            }
        }
    }

    private fun showChannelPlaylists(se: SubEntry, pls: List<SearchHit>) {
        fun label(h: SearchHit): String =
            (if (isFavPlaylist(h.videoId)) "✓  " else "☰  ") + h.title.ifBlank { "Danh sách phát" } + (if (h.count > 0) "  ·  ${h.count} video" else "")
        val all = sheetBtn("＋  Thêm tất cả ${pls.size} playlist", true) { }
        val btns = ArrayList<TextView>()
        all.setOnClickListener {
            var n = 0
            for (h in pls) if (!isFavPlaylist(h.videoId)) {
                val now = System.currentTimeMillis() + n
                favPls.add(0, FavPlaylist(now.toString(), h.title.ifBlank { "Danh sách phát" }, h.videoId, h.count, h.thumb, now, emptyList()))
                n++
            }
            core?.let { FavPlaylists.save(it.settings.sp, favPls) }
            refreshHearts()
            pls.forEachIndexed { i, h -> btns.getOrNull(i)?.text = label(h) }
            toast(if (n > 0) "❤ Đã thêm $n playlist vào Yêu thích" else "Tất cả đã có trong Yêu thích")
            if (favMode) { favTab = 0; renderFavs(0, true) }
        }
        scrollPickDialog("Playlist của kênh ${se.name}  ·  OK để thêm vào Yêu thích", pls.map { label(it) }, all, btns) { i, b ->
            val h = pls[i]
            if (isFavPlaylist(h.videoId)) {
                toast("Playlist này đã có trong Yêu thích")
            } else {
                addFavPlaylist(h)
                b.text = label(h)
                if (favMode) { favTab = 0; renderFavs(0, true) }
            }
        }
    }

    /** Tách mã playlist từ link/mã, lấy tên + ảnh rồi thêm vào Yêu thích > Danh Sách Phát. */
    private fun addFavPlaylistFromLink(raw: String) {
        val id = PlaylistLink.parse(raw) ?: run { toast("Link danh sách phát không hợp lệ"); return }
        if (isFavPlaylist(id)) { toast("Danh sách phát này đã có trong Yêu thích"); return }
        toast("Đang lấy thông tin danh sách phát…")
        scope.launch {
            val meta = withContext(Dispatchers.IO) { SearchService.playlistMeta(id) }
            if (isFavPlaylist(id)) return@launch
            addFavPlaylist(meta ?: SearchHit(id, "", "", 0, "playlist"))
            if (favMode) { favTab = 0; renderFavs(0, true) }
        }
    }

    private fun addFromLink(raw: String) {
        val c = core ?: return
        val q = raw.trim()
        val id = if (q.contains("youtu")) Util.parseVideoId(q) else null
        if (id == null) {
            // Khong co video: thu coi la link/ma playlist -> them ca danh sach vao hang doi
            val pl = PlaylistLink.parse(q)
            if (pl != null) addPlaylist(SearchHit(pl, "", "", 0, "playlist"))
            else toast("Link YouTube không hợp lệ")
            return
        }
        scope.launch {
            val m = withContext(Dispatchers.IO) { Resolver.meta(id) }
            c.controller.addFromTv(
                id, m?.title?.takeIf { it.isNotEmpty() } ?: "YouTube · $id",
                m?.channel ?: "", m?.durationSec ?: 0, false
            )
            toast("Đã thêm bài từ link")
        }
    }

    // ---- tai xuong ----

    private fun markDl(di: IconView, videoId: String) {
        val job = Downloads.jobs[videoId]
        when {
            Downloads.localFile(videoId) != null -> di.set("check", TEAL)
            job != null && job.error == null && !job.done -> di.set("dot", CYAN)
            else -> di.set("download", Color.WHITE)
        }
    }

    private fun refreshDlMarks() {
        for (cv in cardViews) {
            val tg = cv.tag as? CardTag ?: continue
            val di = cv.findViewWithTag<View>("dlicon") as? IconView ?: continue
            markDl(di, tg.hit.videoId)
        }
    }



    private fun downloadCurrent() {
        val cur = core?.controller?.currentItem()
        if (cur == null) {
            toast("Chưa có bài đang phát")
            return
        }
        downloadHit(SearchHit(cur.videoId, cur.title, cur.channel, cur.durationSec))
    }




    private fun filterEdit(hint: String, onChange: (String) -> Unit): EditText {
        val et = EditText(this)
        et.hint = hint
        et.setHintTextColor(MUTED)
        et.setTextColor(TXT)
        et.sz(22)
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.background = box(PANEL2, 18, 2, BORDER)
        et.setPadding(p(18), p(10), p(18), p(10))
        et.setOnFocusChangeListener { _, f -> et.background = if (f) box(PANEL2, 18, maxOf(p(6), 4), RING) else box(PANEL2, 18, 2, BORDER) }
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { onChange(e?.toString() ?: "") }
        })
        return et
    }

    private fun sectionLabel(t: String): TextView = lbl(t, 18, MUTED, true)

    private fun playNowItem(id: String, title: String, channel: String, dur: Int) {
        val c = core ?: return
        try {
            val q = c.controller.add(id, title, channel, dur, "TV", "next", true)
            try { c.controller.playNow(q.itemId) } catch (e: ApiError) { }
        } catch (e: ApiError) {
            toast("Không thêm được bài này")
        }
    }

    // ---- Tai san ve may ----

    private fun downloadHit(h: SearchHit) {
        val c = core ?: return
        if (h.videoId.startsWith("local:")) return
        if (Downloads.localFile(h.videoId) != null) {
            toast("Bài này đã tải về rồi")
            return
        }
        val j = Downloads.jobs[h.videoId]
        if (j != null && !j.done && j.error == null) {
            toast("Bài này đang được tải")
            return
        }
        val audio = c.settings.dlMode == "audio"
        toast("Đang tải: ${h.title}")
        scope.launch {
            val err = withContext(Dispatchers.IO) { Downloads.download(h.videoId, h.title, h.channel, h.durationSec, audio, c.settings.dlHeight) }
            toast(if (err == null) "Đã tải xong: ${h.title}" else "Tải lỗi: $err")
        }
    }

    private fun downloadMany(list: List<SearchHit>) {
        val c = core ?: return
        val todo = list.filter { it.kind == "video" && !it.videoId.startsWith("local:") && Downloads.localFile(it.videoId) == null }
        if (todo.isEmpty()) {
            toast("Không có bài nào cần tải")
            return
        }
        val audio = c.settings.dlMode == "audio"
        val gen = Downloads.cancelGen
        toast("Bắt đầu tải ${todo.size} bài")
        scope.launch {
            for (h in todo) {
                if (Downloads.cancelGen != gen) break
                withContext(Dispatchers.IO) { Downloads.download(h.videoId, h.title, h.channel, h.durationSec, audio, c.settings.dlHeight) }
            }
            toast("Đã xong tác vụ tải")
        }
    }

    private fun onDownloadsChanged() {
        val n = Downloads.activeCount()
        dlBadge.text = n.toString()
        dlBadge.visibility = if (n > 0) View.VISIBLE else View.GONE
        refreshDlMarks()
        if (dlDialog?.isShowing == true) {
            renderDlProgress()
            val cnt = Downloads.list().size
            if (cnt != dlLastCount) {
                dlLastCount = cnt
                renderDlLibrary()
                renderDlScopes()
            }
        }
    }

    private fun showDownloads() {
        val c = core ?: return
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(lbl("Tải sẵn về máy", 32, TXT, true), lin(-1, -2))
        root.addView(
            lbl("Bài đã tải sẽ phát từ file trong máy, không cần mạng. Bài nào mất file thì app tự phát trực tuyến.", 18, MUTED, false, 2),
            lin(-1, -2, t = 6)
        )
        // Thu muc luu
        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        fr.gravity = Gravity.CENTER_VERTICAL
        val pathBox = LinearLayout(this)
        pathBox.orientation = LinearLayout.HORIZONTAL
        pathBox.gravity = Gravity.CENTER_VERTICAL
        pathBox.background = box(PANEL2, 18, 2, BORDER)
        pathBox.setPadding(p(16), 0, p(16), 0)
        pathBox.addView(IconView(this, "folder", 0xFFFFC107.toInt()), lin(p(24), p(24)))
        pathBox.addView(lbl(Downloads.folderPath(), 18, TXT, true, 1), lin(0, -2, 1f, l = 10))
        fr.addView(pathBox, lin(0, p(56), 1f))
        fr.addView(sheetBtn("Quét lại", false) {
            dlLastCount = -1
            onDownloadsChanged()
            toast("Đã quét lại thư mục")
        }, lin(p(140), p(56), l = 10))
        root.addView(fr, lin(-1, -2, t = 12))

        var styleQualHook: (() -> Unit)? = null
        // Kieu tai
        val mr = LinearLayout(this)
        mr.orientation = LinearLayout.HORIZONTAL
        mr.gravity = Gravity.CENTER_VERTICAL
        mr.addView(lbl("Kiểu tải:", 18, MUTED), lin(-2, -2, r = 12))
        val bVideo = sheetBtn("Hình + tiếng", false) {}
        val bAudio = sheetBtn("Chỉ tiếng (m4a)", false) {}
        fun styleMode() {
            val vid = c.settings.dlMode != "audio"
            for ((b, on) in listOf(bVideo to vid, bAudio to !vid)) {
                focusable(
                    b,
                    if (on) box(0xFF00838F.toInt(), 20) else box(BTN, 20, 2, BTN_BORDER),
                    box(if (on) 0xFF00838F.toInt() else FOCUS2, 20, 3, CYAN)
                )
            }
        }
        bVideo.setOnClickListener { c.settings.dlMode = "video"; styleMode(); styleQualHook?.invoke() }
        bAudio.setOnClickListener { c.settings.dlMode = "audio"; styleMode(); styleQualHook?.invoke() }
        styleMode()
        mr.addView(bVideo, lin(p(190), p(50), r = 10))
        mr.addView(bAudio, lin(p(230), p(50)))
        root.addView(mr, lin(-1, -2, t = 12))

        // Chat luong tai (chi ap dung khi tai hinh + tieng)
        val qr = LinearLayout(this)
        qr.orientation = LinearLayout.HORIZONTAL
        qr.gravity = Gravity.CENTER_VERTICAL
        qr.addView(lbl("Chất lượng:", 18, MUTED), lin(-2, -2, r = 12))
        val qOpts = listOf(360 to "360p", 720 to "720p", 1080 to "1080p", 9999 to "Cao nhất")
        val qBtns = qOpts.map { (h, name) -> sheetBtn(name, false) { } }
        fun styleQual() {
            val enabled = c.settings.dlMode != "audio"
            for ((i, b) in qBtns.withIndex()) {
                val on = enabled && c.settings.dlHeight == qOpts[i].first
                focusable(
                    b,
                    if (on) box(0xFF00838F.toInt(), 20) else box(BTN, 20, 2, BTN_BORDER),
                    box(if (on) 0xFF00838F.toInt() else FOCUS2, 20, 3, CYAN)
                )
                b.alpha = if (enabled) 1f else 0.45f
            }
        }
        for ((i, b) in qBtns.withIndex()) {
            b.setOnClickListener {
                if (c.settings.dlMode == "audio") { toast("Đang chọn Chỉ tiếng — chọn Hình + tiếng để đổi chất lượng") }
                else { c.settings.dlHeight = qOpts[i].first; styleQual() }
            }
            qr.addView(b, lin(p(if (i == 3) 160 else 120), p(50), r = 10))
        }
        styleQual()
        styleQualHook = { styleQual() }
        root.addView(qr, lin(-1, -2, t = 10))
        root.addView(
            lbl("Trên 720p app tải hình và tiếng riêng rồi ghép lại: file nặng hơn, tải lâu hơn. Video không có chất lượng đã chọn sẽ tự lấy mức gần nhất.", 16, MUTED, false, 2),
            lin(-1, -2, t = 6)
        )

        // Pham vi tai
        root.addView(sectionLabel("PHẠM VI TẢI"), lin(-1, -2, t = 18, b = 6))
        val sb = LinearLayout(this)
        sb.orientation = LinearLayout.VERTICAL
        dlScopeBox = sb
        root.addView(sb, lin(-1, -2))

        // Bai da tai san
        val lh = LinearLayout(this)
        lh.orientation = LinearLayout.HORIZONTAL
        lh.gravity = Gravity.CENTER_VERTICAL
        val lt = sectionLabel("")
        dlLibTitle = lt
        lh.addView(lt, lin(0, -2, 1f))
        lh.addView(sheetBtn("+ Thêm tất cả vào hàng đợi", false) {
            val l = Downloads.list().map { SearchHit(it.videoId, it.title, it.channel, it.durationSec) }
            val n = core?.controller?.addMany(l, "TV") ?: 0
            toast(if (n > 0) "Đã thêm $n bài vào hàng đợi" else "Không thêm được bài nào")
        }, lin(-2, p(46)))
        root.addView(lh, lin(-1, -2, t = 18, b = 8))
        root.addView(filterEdit("Lọc theo tên bài đã tải…") { dlFilter = it; renderDlLibrary() }, lin(-1, p(58)))
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        dlLibBox = lb
        val lsv = ScrollView(this)
        lsv.isVerticalScrollBarEnabled = false
        lsv.addView(lb, FrameLayout.LayoutParams(-1, -2))
        root.addView(lsv, lin(-1, p(230), t = 8))

        // Tien do
        val ph = LinearLayout(this)
        ph.orientation = LinearLayout.HORIZONTAL
        ph.gravity = Gravity.CENTER_VERTICAL
        ph.addView(sectionLabel("TIẾN ĐỘ"), lin(0, -2, 1f))
        ph.addView(sheetBtn("Huỷ tất cả", false) {
            Downloads.cancelAll()
            toast("Đã huỷ các tác vụ tải")
        }, lin(p(170), p(46), r = 8))
        ph.addView(sheetBtn("Xoá dòng đã xong", false) { Downloads.clearFinished() }, lin(p(230), p(46)))
        root.addView(ph, lin(-1, -2, t = 16, b = 6))
        val pb = LinearLayout(this)
        pb.orientation = LinearLayout.VERTICAL
        dlProgBox = pb
        root.addView(pb, lin(-1, -2))

        val foot = lbl("", 18, MUTED, false, 1)
        dlFoot = foot
        root.addView(foot, lin(-1, -2, t = 14))

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(root, FrameLayout.LayoutParams(-1, -2))
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.addView(sv, lin(-1, p(760)))
        var dlg: AlertDialog? = null
        val closeRow = LinearLayout(this)
        closeRow.orientation = LinearLayout.HORIZONTAL
        closeRow.addView(spacer(), lin(0, 1, 1f))
        closeRow.addView(sheetBtn("ĐÓNG", true) { dlg?.dismiss() }, lin(p(160), p(56)))
        holder.addView(closeRow, lin(-1, -2, t = 12))
        dlLastCount = Downloads.list().size
        renderDlScopes()
        renderDlLibrary()
        renderDlProgress()
        dlg = showSheet(holder, 1100)
        dlDialog = dlg
    }

    private fun renderDlScopes() {
        val b = dlScopeBox ?: return
        val c = core ?: return
        b.removeAllViews()
        val favL = favs.map { SearchHit(it.videoId, it.title, it.channel, it.durationSec) }
        val qL = ArrayList<SearchHit>()
        c.controller.currentItem()?.let { qL.add(SearchHit(it.videoId, it.title, it.channel, it.durationSec)) }
        c.controller.queueItems().forEach { qL.add(SearchHit(it.videoId, it.title, it.channel, it.durationSec)) }
        for ((name, list) in listOf("Yêu thích" to favL, "Hàng đợi hiện tại" to qL)) {
            val ok = list.filter { !it.videoId.startsWith("local:") }
            val have = ok.count { Downloads.localFile(it.videoId) != null }
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(8), p(6), p(8), p(6))
            r.addView(lbl(name, 24, TXT, true), lin(0, -2, 1f))
            val chip = lbl("đã tải $have/${ok.size}", 17, MUTED, true)
            chip.background = box(PANEL2, 16)
            chip.setPadding(p(12), p(4), p(12), p(4))
            r.addView(chip, lin(-2, -2, r = 12))
            r.addView(sheetBtn("Tải về", true) { downloadMany(ok) }, lin(p(120), p(46)))
            b.addView(r, lin(-1, -2))
        }
    }

    private fun renderDlLibrary() {
        val lb = dlLibBox ?: return
        val all = Downloads.list()
        dlLibTitle?.text = "BÀI ĐÃ TẢI SẴN · ${all.size} bài"
        dlFoot?.text = "${all.size} bài đã tải sẵn trong thư mục này"
        val f = dlFilter.trim().lowercase()
        val list = if (f.isEmpty()) all else all.filter { it.title.lowercase().contains(f) || it.channel.lowercase().contains(f) }
        lb.removeAllViews()
        if (list.isEmpty()) {
            lb.addView(lbl(if (all.isEmpty()) "Chưa có bài nào được tải sẵn." else "Không có bài khớp bộ lọc.", 19, MUTED), lin(-1, -2, l = 8, t = 8))
            return
        }
        for (e in list.take(100)) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(8), p(6), p(8), p(6))
            r.addView(IconView(this, "note", PINK), lin(p(26), p(26)))
            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.addView(lbl(e.title, 22, TXT, true, 1), lin(-1, -2))
            val kind = if (e.file.extension == "m4a") "Chỉ tiếng" else "Hình + tiếng"
            val mb = String.format(Locale.US, "%d MB", maxOf(1L, e.file.length() / 1048576L))
            info.addView(lbl("$kind · $mb", 16, MUTED, false, 1), lin(-1, -2, t = 2))
            r.addView(info, lin(0, -2, 1f, l = 12))
            r.addView(sheetBtn("Phát ngay", true) { playNowItem(e.videoId, e.title, e.channel, e.durationSec) }, lin(p(130), p(44), l = 8))
            r.addView(sheetBtn("+ Hàng đợi", false) { addHit(SearchHit(e.videoId, e.title, e.channel, e.durationSec), false) }, lin(p(140), p(44), l = 8))
            r.addView(sheetBtn("Xoá", false) {
                Downloads.delete(e.videoId)
                toast("Đã xoá: ${e.title}")
            }, lin(p(80), p(44), l = 8))
            lb.addView(r, lin(-1, -2))
        }
    }

    private fun renderDlProgress() {
        val pb = dlProgBox ?: return
        pb.removeAllViews()
        val jobs = Downloads.jobs.values.toList()
        if (jobs.isEmpty()) {
            pb.addView(lbl("Chưa có bài nào đang tải. Bấm \"Tải về\" ở một phạm vi phía trên.", 19, MUTED), lin(-1, -2, l = 8, t = 4))
            return
        }
        for (j in jobs) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(8), p(6), p(8), p(6))
            r.addView(lbl(j.title.ifBlank { j.videoId }, 21, TXT, false, 1), lin(0, -2, 1f))
            val st = when {
                j.error != null -> lbl("Lỗi: ${j.error}", 17, RED, true, 1)
                j.done -> lbl("Xong", 19, GREEN, true)
                else -> lbl("${j.pct}%", 19, CYAN, true)
            }
            r.addView(st, lin(-2, -2, l = 12))
            pb.addView(r, lin(-1, -2))
        }
    }

    // ---- Nhac & video trong may ----

    private fun showLocal() {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("Nhạc & video trong máy", 32, TXT, true), lin(-1, -2))
        val br = LinearLayout(this)
        br.orientation = LinearLayout.HORIZONTAL
        br.addView(sheetBtn("Chọn & phát ngay…", true) { pickFiles(true) }, lin(p(290), p(58), r = 10))
        br.addView(sheetBtn("+ Thêm file…", false) { pickFiles(false) }, lin(p(190), p(58), r = 10))
        br.addView(sheetBtn("+ Thêm thư mục…", false) { pickTree() }, lin(p(240), p(58)))
        body.addView(br, lin(-1, -2, t = 14))
        body.addView(
            lbl("Phát được: mp3, m4a, wav, flac, ogg, opus, aac · mp4, mkv, webm, mov, m4v", 17, MUTED, false, 2),
            lin(-1, -2, t = 8)
        )
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        localChipBox = chips
        val hs = android.widget.HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chips, FrameLayout.LayoutParams(-2, -2))
        body.addView(hs, lin(-1, -2, t = 10))
        body.addView(filterEdit("Lọc theo tên bài hoặc tên thư mục") { localFilter = it; renderLocalList() }, lin(-1, p(58), t = 10))
        val st = lbl("", 17, MUTED, false, 1)
        localStatus = st
        body.addView(st, lin(-1, -2, l = 6, t = 6))
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        localListBox = lb
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(lb, FrameLayout.LayoutParams(-1, -2))
        body.addView(sv, lin(-1, p(400), t = 4))
        var dlg: AlertDialog? = null
        val fr = LinearLayout(this)
        fr.orientation = LinearLayout.HORIZONTAL
        fr.gravity = Gravity.END
        val addAll = sheetBtn("THÊM TẤT CẢ VÀO HÀNG ĐỢI (0)", true) {
            val l = filteredLocal().map { SearchHit(it.id, it.title, it.folder, 0) }
            val n = core?.controller?.addMany(l, "TV") ?: 0
            toast(if (n > 0) "Đã thêm $n bài vào hàng đợi" else "Không thêm được bài nào")
        }
        localAddAll = addAll
        fr.addView(addAll, lin(p(520), p(60), r = 12))
        fr.addView(sheetBtn("ĐÓNG", false) { dlg?.dismiss() }, lin(p(150), p(60)))
        body.addView(fr, lin(-1, -2, t = 14))
        dlg = showSheet(body, 1060)
        localDlg = dlg
        rescanLocal()
    }

    private fun filteredLocal(): List<LocalItem> {
        val f = localFilter.trim().lowercase()
        return if (f.isEmpty()) localItems else localItems.filter { it.title.lowercase().contains(f) || it.folder.lowercase().contains(f) }
    }

    private fun rescanLocal() {
        localStatus?.text = "Đang quét…"
        scope.launch {
            val items = withContext(Dispatchers.IO) { LocalLib.scan() }
            localItems = items
            renderLocalChips()
            renderLocalList()
            val ids = pendingPlayIds
            pendingPlayIds = emptyList()
            if (ids.isNotEmpty()) {
                val got = ids.mapNotNull { id -> items.firstOrNull { it.id == id } }
                got.firstOrNull()?.let { playNowItem(it.id, it.title, it.folder, 0) }
                got.drop(1).forEach { addHit(SearchHit(it.id, it.title, it.folder, 0), false) }
            }
        }
    }

    private fun renderLocalChips() {
        val cb = localChipBox ?: return
        cb.removeAllViews()
        fun chip(label: String, onRemove: () -> Unit) {
            val ch = LinearLayout(this)
            ch.orientation = LinearLayout.HORIZONTAL
            ch.gravity = Gravity.CENTER_VERTICAL
            ch.background = box(PANEL2, 22, 2, BORDER)
            ch.setPadding(p(14), p(4), p(6), p(4))
            ch.addView(IconView(this, "folder", 0xFFFFC107.toInt()), lin(p(22), p(22)))
            ch.addView(lbl(label, 19, TXT, false, 1), lin(-2, -2, l = 8, r = 8))
            val x = FrameLayout(this)
            focusable(x, box(BTN, 18), box(FOCUS2, 18, 3, CYAN))
            x.addView(IconView(this, "close", TXT), FrameLayout.LayoutParams(p(18), p(18), Gravity.CENTER))
            x.setOnClickListener { onRemove() }
            ch.addView(x, lin(p(34), p(34)))
            cb.addView(ch, lin(-2, -2, r = 10))
        }
        for (t in LocalLib.trees()) chip(LocalLib.treeLabel(t)) {
            LocalLib.removeTree(t)
            rescanLocal()
        }
        val nf = LocalLib.files().size
        if (nf > 0) chip("$nf file lẻ") {
            LocalLib.clearFiles()
            rescanLocal()
        }
    }

    private fun renderLocalList() {
        val lb = localListBox ?: return
        val list = filteredLocal()
        localAddAll?.text = "THÊM TẤT CẢ VÀO HÀNG ĐỢI (${list.size})"
        localStatus?.text = when {
            localItems.isEmpty() -> "Chưa có nhạc/video nào. Bấm “+ Thêm thư mục…” hoặc “+ Thêm file…”."
            list.size > 150 -> "Hiển thị 150/${list.size} bài, gõ để lọc"
            else -> "${list.size} bài"
        }
        lb.removeAllViews()
        for (it in list.take(150)) {
            val item = it
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(8), p(6), p(8), p(6))
            r.addView(IconView(this, "note", PINK), lin(p(26), p(26)))
            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.addView(lbl(item.title, 22, TXT, true, 1), lin(-1, -2))
            val mb = String.format(Locale.US, "%d MB", maxOf(1L, item.sizeBytes / 1048576L))
            info.addView(lbl("${item.folder} · $mb${if (item.isVideo) " · video" else ""}", 16, MUTED, false, 1), lin(-1, -2, t = 2))
            r.addView(info, lin(0, -2, 1f, l = 12))
            r.addView(sheetBtn("Phát ngay", true) { playNowItem(item.id, item.title, item.folder, 0) }, lin(p(140), p(46), l = 8))
            r.addView(sheetBtn("+ Hàng đợi", false) { addHit(SearchHit(item.id, item.title, item.folder, 0), false) }, lin(p(150), p(46), l = 8))
            lb.addView(r, lin(-1, -2))
        }
    }

    private fun pauseForPicker() {
        val c = core
        voiceWasPlaying = c != null && lastUi.state == PState.PLAYING
        if (voiceWasPlaying) c?.controller?.pause()
    }

    private fun pickFiles(playNow: Boolean) {
        pauseForPicker()
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*"))
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            startActivityForResult(i, if (playNow) REQ_PICK_PLAY else REQ_PICK_FILES)
        } catch (e: Exception) {
            toast("TV này chưa hỗ trợ chọn file")
            resumeAfterVoice()
        }
    }

    private fun pickTree() {
        pauseForPicker()
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            startActivityForResult(i, REQ_PICK_TREE)
        } catch (e: Exception) {
            toast("TV này chưa hỗ trợ chọn thư mục")
            resumeAfterVoice()
        }
    }

    private fun handlePick(req: Int, data: Intent) {
        if (req == REQ_PICK_TREE) {
            val u = data.data ?: return
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
            LocalLib.addTree(u.toString())
        } else {
            val uris = ArrayList<android.net.Uri>()
            data.data?.let { uris.add(it) }
            val cd = data.clipData
            if (cd != null) for (k in 0 until cd.itemCount) cd.getItemAt(k).uri?.let { uris.add(it) }
            if (uris.isEmpty()) return
            for (u in uris) {
                try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
            }
            val strs = uris.map { it.toString() }.distinct()
            LocalLib.addFiles(strs)
            if (req == REQ_PICK_PLAY) pendingPlayIds = strs.map { LocalLib.idOf(it) }
        }
        rescanLocal()
    }

    // ------------------------------------------------------------------ dang nhap Google (spec muc 3, 5)

    private val AccountDialog by lazy { AccountSheets() }

    private inner class AccountSheets {
        private var dlg: AlertDialog? = null
        private var job: kotlinx.coroutines.Job? = null

        fun open() {
            if (GoogleAccount.accounts().isEmpty()) login() else list()
        }

        /** Thay hop thoai dang mo. [backToList]: BACK quay ve danh sach tai khoan. */
        private fun sheet(title: String, backToList: Boolean, fill: (LinearLayout) -> Unit) {
            job?.cancel()
            dlg?.dismiss()
            if (isFinishing || isDestroyed) return
            val body = LinearLayout(this@MainActivity)
            body.orientation = LinearLayout.VERTICAL
            body.addView(lbl(title, 28, TXT, true), lin(-1, -2, b = 12))
            fill(body)
            val scroll = android.widget.ScrollView(this@MainActivity)
            scroll.addView(body)
            val d = showSheet(scroll, 620)
            d.setOnCancelListener {
                job?.cancel()
                if (backToList && GoogleAccount.accounts().isNotEmpty()) list()
            }
            dlg = d
        }

        private fun row(body: LinearLayout, text: String, red: Boolean = false, act: () -> Unit): View {
            val b = sheetBtn(text, red, act)
            body.addView(b, lin(-1, p(56), t = 10))
            return b
        }

        private fun list() {
            sheet("Tài khoản Google", false) { body ->
                val cur = GoogleAccount.current()?.uid
                var first: View? = null
                for (a in GoogleAccount.accounts()) {
                    val mark = if (a.uid == cur) "✔ " else ""
                    val dead = if (a.dead) " (cần đăng nhập lại)" else ""
                    val v = row(body, mark + a.name + dead) {
                        if (a.dead) login() else {
                            GoogleAccount.select(a.uid)
                            Resolver.clearAll()
                            dlg?.dismiss()
                            toast("Đang dùng: ${a.name}")
                            importHistory()
                        }
                    }
                    if (first == null) first = v
                }
                row(body, "Lịch sử YouTube") { history() }
                row(body, "＋ Thêm tài khoản") { login() }
                row(body, "Đăng xuất tài khoản đang dùng", true) {
                    dlg?.dismiss()
                    scope.launch {
                        withContext(Dispatchers.IO) { GoogleAccount.logout() }
                        Resolver.clearAll()
                        toast("Đã đăng xuất")
                    }
                }
                first?.post { first?.requestFocus() }
            }
        }

        private fun importHistory() {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    try { YtAccountApi.importHistory() } catch (e: Exception) { CrashLog.soft("GG-HISTORY", e); -1 }
                }
                if (n > 0) toast("Đã thêm $n video từ lịch sử YouTube")
                else if (n < 0) toast("Chưa tải được lịch sử YouTube")
            }
        }

        private fun failed(message: String) {
            sheet("Đăng nhập Google", true) { body ->
                body.addView(lbl(message, 22, TXT), lin(-1, -2))
                val v = row(body, "Thử lại") { login() }
                v.post { v.requestFocus() }
            }
        }

        private fun login() {
            var status: TextView? = null
            var qrBox: LinearLayout? = null
            sheet("Đăng nhập Google", true) { body ->
                val holder = LinearLayout(this@MainActivity)
                holder.orientation = LinearLayout.VERTICAL
                holder.gravity = Gravity.CENTER_HORIZONTAL
                body.addView(holder, lin(-1, -2))
                qrBox = holder
                val s = lbl("Đang lấy mã...", 20, MUTED)
                body.addView(s, lin(-1, -2, t = 10))
                status = s
                val v = row(body, "Huỷ") { dlg?.cancel() }
                v.post { v.requestFocus() }
            }
            job = scope.launch {
                val code = try {
                    withContext(Dispatchers.IO) { GoogleAccount.requestCode() }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed("Không lấy được mã: ${e.message}")
                    return@launch
                }
                val holder = qrBox ?: return@launch
                holder.addView(android.widget.ImageView(this@MainActivity).apply { setImageBitmap(makeQr(code.url, p(240))) },
                    lin(p(240), p(240)))
                holder.addView(lbl("Trên điện thoại, mở ${code.url} và nhập mã:", 20, TXT), lin(-2, -2, t = 10))
                holder.addView(lbl(code.userCode, 40, CYAN, true), lin(-2, -2, t = 6))
                status?.text = "Đang chờ bạn xác nhận... Chỉ nên dùng tài khoản phụ."
                var wait = code.intervalSec
                val deadline = android.os.SystemClock.elapsedRealtime() + code.expiresSec * 1000
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    kotlinx.coroutines.delay(wait * 1000)
                    val r = try {
                        withContext(Dispatchers.IO) { GoogleAccount.poll(code) }
                    } catch (e: java.io.IOException) {
                        continue   // mat mang: hoi tiep
                    }
                    when (r) {
                        is GoogleAccount.Poll.Pending -> {}
                        is GoogleAccount.Poll.SlowDown -> wait += 5
                        is GoogleAccount.Poll.Failed -> { failed("Đăng nhập không thành công: ${r.error}"); return@launch }
                        is GoogleAccount.Poll.Done -> {
                            Resolver.clearAll()
                            dlg?.dismiss()
                            toast("Đã đăng nhập: ${r.account.name}")
                            importHistory()
                            return@launch
                        }
                    }
                }
                failed("Mã đã hết hạn.")
            }
        }

        private fun history() {
            sheet("Lịch sử YouTube", true) { body ->
                val st = lbl("Đang tải...", 20, MUTED)
                body.addView(st, lin(-1, -2))
                job = scope.launch {
                    val hits = withContext(Dispatchers.IO) {
                        try {
                            val t = GoogleAccount.token()
                            if (t.isEmpty()) null else YtAccountApi.history(t)
                        } catch (e: Exception) {
                            CrashLog.soft("GG-HISTORY", e)
                            null
                        }
                    }
                    st.text = if (hits == null) "Không tải được. Kiểm tra mạng hoặc đăng nhập lại."
                    else if (hits.isEmpty()) "Lịch sử trống." else "${minOf(hits.size, 150)}/${hits.size} video"
                    var first: View? = null
                    for (h in hits.orEmpty().take(150)) {
                        val v = row(body, if (h.title.length > 45) h.title.take(45) + "…" else h.title) {
                            playNowItem(h.videoId, h.title, h.channel, h.durationSec)
                            dlg?.dismiss()
                        }
                        if (first == null) first = v
                    }
                    first?.requestFocus()
                }
            }
        }
    }

    private fun showSettings(sel: Int = 0) {
        val c = core ?: return
        val s = c.settings
        val two = s.settingsTwoCols
        var dlg: AlertDialog? = null
        fun onOff(b: Boolean) = if (b) "BẬT" else "TẮT"
        class SRow(val label: String, val value: () -> String, val reopen: Boolean = false, val act: () -> Unit)
        val rows = listOf(
            SRow("Trình phát", { s.backend }) {
                s.backend = when (s.backend) { "AUTO" -> "EXOPLAYER"; "EXOPLAYER" -> "IFRAME"; else -> "AUTO" }
                c.controller.applyBackendChange()
            },
            SRow("Độ phân giải tối đa", { "${s.maxHeight}p" }) {
                c.controller.setMaxHeight(when (s.maxHeight) { 360 -> 480; 480 -> 720; 720 -> 1080; else -> 360 })
            },
            SRow("Tự phát gợi ý khi hết hàng đợi", { onOff(s.seedAutoplay) }) { s.seedAutoplay = !s.seedAutoplay; c.controller.applySeedChange() },
            if (ytMode) SRow("Số ô mỗi hàng (STUBE)", { if (oldMode) "${minOf(s.ytGridCols, 3)} (Old tối đa 3)" else s.ytGridCols.toString() }) {
                s.ytGridCols = if (s.ytGridCols >= 5) 2 else s.ytGridCols + 1   // ap dung o lan tai danh sach tiep theo
                toast("Số ô mỗi hàng: ${if (oldMode) minOf(s.ytGridCols, 3) else s.ytGridCols} (áp dụng khi mở lại danh sách)")
            } else SRow("Số bài mỗi hàng kết quả", { s.gridCols.toString() }) {
                s.gridCols = when (s.gridCols) { 1 -> 2; 2 -> 3; 3 -> 4; else -> 1 }
                applyGridCols(s.gridCols)
            },
            SRow(if (ytMode) "Tự phóng lớn video sau (STUBE)" else "Tự phóng lớn video sau (Music)", { if (fsSecOf(s) == 0) "TẮT" else "${fsSecOf(s)} giây" }) { cycleFullscreenSec(false) },
            SRow("Tự đồng bộ mỗi", { fmtSyncSec(s.syncSec) }) {
                val opts = intArrayOf(30, 60, 120, 300, 600, 1800)
                val i = opts.indexOf(s.syncSec)
                s.syncSec = opts[(i + 1) % opts.size]   // i = -1 (gia tri la) -> ve 30 giay
                CloudSync.startLoop()                      // ap dung ngay chu ky moi
            },
            SRow("Phụ đề (CC)", { if (s.subsOff) "TẮT" else "BẬT" }) { s.subsOff = !s.subsOff; c.controller.applySubsChange() },
            SRow("Đăng nhập Google", { GoogleAccount.current()?.name ?: "Chưa đăng nhập" }) {
                dlg?.dismiss()
                AccountDialog.open()
            },
            SRow("Lưu lịch sử YouTube", { onOff(GoogleAccount.historyEnabled) }) {
                GoogleAccount.historyEnabled = !GoogleAccount.historyEnabled
            },
            SRow("Kiểm tra cập nhật", { "v${Updater.currentName(this)}" }) { checkUpdate(true) },
            SRow("Hiển thị 2 cột", { onOff(two) }, true) { s.settingsTwoCols = !two }
        )
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl("⚙  Cài đặt SPLAYER", 30, TXT, true), lin(-1, -2, b = 12))
        // Nut xanh la tren cung: Huong Dan Su Dung (mo thang tab cua che do dang dung)
        body.addView(
            UserGuide.button(this, 0, p(60), p(26).toFloat(), if (ytMode) 1 else 0) { UserGuide.show(this, if (ytMode) 1 else 0) },
            lin(-1, p(60), b = 12)
        )

        // Do rong cot ten = ten dai nhat cua cot do -> nut BAT/TAT nam sat ngay sau ten, khong bi day ra xa
        val meter = lbl("", 21, TXT, true)
        val colW = IntArray(2)
        rows.forEachIndexed { i, r ->
            val col = if (two) i % 2 else 0
            colW[col] = maxOf(colW[col], Math.ceil(meter.paint.measureText(r.label).toDouble()).toInt() + p(6))
        }
        val cells = ArrayList<View>()
        val pills = ArrayList<TextView>()
        fun pillColor(v: String) = when (v) { "TẮT" -> MUTED; "BẬT" -> GREEN; else -> CYAN }
        fun refreshAll() {
            rows.forEachIndexed { i, r ->
                val v = r.value()
                pills[i].text = v
                pills[i].setTextColor(pillColor(v))
            }
        }
        fun cell(i: Int): View {
            val r = rows[i]
            val v = LinearLayout(this)
            v.orientation = LinearLayout.HORIZONTAL
            v.gravity = Gravity.CENTER_VERTICAL
            v.setPadding(p(16), p(8), p(16), p(8))
            focusable(v, box(PANEL2, 16, 2, BORDER), box(FOCUS, 16, 3, CYAN))
            v.addView(lbl(r.label, 21, TXT, true, 1), lin(colW[if (two) i % 2 else 0], -2))
            val init = r.value()
            val pill = lbl(init, 21, pillColor(init), true, 1)
            pill.setPadding(p(12), p(4), p(12), p(4))
            pill.background = box(0x22FFFFFF, 12)
            v.addView(pill, lin(-2, -2, l = 10))
            pills.add(pill)
            v.setOnClickListener {
                r.act()
                if (r.reopen) {
                    dlg?.dismiss()
                    showSettings(i)
                } else {
                    qualText.text = "Tối đa ${s.maxHeight}p · ${s.backend}"
                    refreshAll()
                }
            }
            cells.add(v)
            return v
        }
        if (two) {
            var i = 0
            while (i < rows.size) {
                val line = LinearLayout(this)
                line.orientation = LinearLayout.HORIZONTAL
                line.addView(cell(i), lin(0, p(60), 1f, r = 10))
                if (i + 1 < rows.size) line.addView(cell(i + 1), lin(0, p(60), 1f)) else line.addView(View(this), lin(0, p(60), 1f))
                body.addView(line, lin(-1, -2, b = 10))
                i += 2
            }
        } else {
            for (i in rows.indices) body.addView(cell(i), lin(-1, p(60), b = 10))
        }
        val reset = sheetBtn("Khôi phục 5 thể loại mặc định", false) {
            val have = cats.map { it.name }
            Cats.defaults().filter { it.name !in have }.reversed().forEach { cats.add(0, it) }
            Cats.save(c.settings.sp, cats)
            selCat = -1
            renderCats()
            toast("Đã khôi phục các thể loại mặc định")
        }
        val pair = sheetBtn("Đặt lại ghép nối", true) { dlg?.dismiss(); confirmReset() }
        val done = sheetBtn("XONG", false) { dlg?.dismiss() }
        if (two) {
            val ar = LinearLayout(this)
            ar.orientation = LinearLayout.HORIZONTAL
            ar.addView(reset, lin(0, p(56), 1.4f, r = 10))
            ar.addView(pair, lin(0, p(56), 1f, r = 10))
            ar.addView(done, lin(0, p(56), 0.7f))
            body.addView(ar, lin(-1, -2, t = 6))
        } else {
            body.addView(reset, lin(-1, p(56), t = 6))
            body.addView(pair, lin(-1, p(56), t = 10))
            body.addView(done, lin(-1, p(56), t = 10))
        }
        dlg = showSheet(body, if (two) 1000 else 620)
        cells.getOrNull(sel.coerceIn(0, cells.size - 1))?.post { cells.getOrNull(sel.coerceIn(0, cells.size - 1))?.requestFocus() }
    }

    /** manual = true: bam tu Cai dat (bao ca khi la ban moi nhat / loi). false: tu dong luc mo app (chi bao khi co ban moi). */
    private fun checkUpdate(manual: Boolean) {
        if (manual) toast("Đang kiểm tra cập nhật...")
        val show: (Updater.Info) -> Unit = { info -> showUpdateDialog(info) }
        if (!manual) { Updater.autoCheck(this, show); return }
        Updater.check(this) { r ->
            when (r) {
                is Updater.Result.Available -> show(r.info)
                is Updater.Result.UpToDate -> toast("Đang dùng bản mới nhất (v${Updater.currentName(this)})")
                is Updater.Result.Failed -> toast(r.reason)
            }
        }
    }

    private var updateNoticeShowing = false
    private var updating = false

    /** Thong bao cap nhat: khung DO to, giua man hinh. Nut CAP NHAT o dau (ben trai, duoc chon san), BO QUA ben phai. */
    private fun showUpdateDialog(info: Updater.Info) {
        if (isFinishing || isDestroyed || updateNoticeShowing || updating) return
        updateNoticeShowing = true
        dialogs++
        val d = android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.background = box(0xFFD32F2F.toInt(), 28, 5, Color.WHITE)
        card.setPadding(p(44), p(36), p(44), p(36))

        fun centered(t: TextView): TextView { t.gravity = Gravity.CENTER; return t }
        card.addView(logoView(p(120)))
        card.addView(centered(lbl("CÓ BẢN CẬP NHẬT MỚI", 46, Color.WHITE, true)), lin(-1, -2))
        card.addView(
            centered(lbl("${info.tag}   (đang dùng v${Updater.currentName(this)})", 30, 0xFFFFE3E3.toInt(), true)),
            lin(-1, -2, t = 10)
        )
        val notes = info.notes.trim().replace("\n", " ").take(140)
        if (notes.isNotEmpty()) card.addView(centered(lbl(notes, 22, 0xFFFFD0D0.toInt(), false, 3)), lin(-1, -2, t = 10))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        fun bigBtn(text: String, textColor: Int, normal: Int, focus: Int, ring: Int, act: () -> Unit): TextView {
            val b = lbl(text, 34, textColor, true)
            b.gravity = Gravity.CENTER
            focusable(b, box(normal, 20, 3, Color.WHITE), box(focus, 20, 8, ring))
            b.setOnClickListener { act() }
            return b
        }
        val upd = bigBtn("CẬP NHẬT", 0xFFD32F2F.toInt(), Color.WHITE, 0xFFFFEB3B.toInt(), Color.BLACK) {
            d.dismiss()
            startUpdate(info)
        }
        val skip = bigBtn("BỎ QUA", Color.WHITE, 0xFF8E0000.toInt(), 0xFF5A0000.toInt(), Color.WHITE) {
            Updater.skipVersion(this, info.minor)
            d.dismiss()
        }
        row.addView(upd, lin(0, p(84), 1f, r = 14))
        row.addView(skip, lin(0, p(84), 1f))
        card.addView(row, lin(-1, -2, t = 26))

        d.setContentView(card)
        d.setOnDismissListener { dialogs--; updateNoticeShowing = false }
        d.setCancelable(true)   // BACK = dong tam (se nhac lai o lan kiem tra sau)
        d.window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.setDimAmount(0.75f)
            w.setGravity(Gravity.CENTER)
            w.setLayout((resources.displayMetrics.widthPixels * 0.62f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        d.show()
        upd.post { upd.requestFocus() }
    }

    /** Tai APK trong app (nhanh: 4 luong song song, tam dung video luc tai) roi mo trinh cai dat cua Android. */
    private fun startUpdate(info: Updater.Info) {
        val url = info.apkUrl
        if (url == null) {   // release khong co file .apk -> mo trang release de tai tay
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.pageUrl))) } catch (e: Throwable) { toast("Không mở được trình duyệt") }
            return
        }
        if (!Updater.canInstall(this)) {
            track(
                AlertDialog.Builder(this)
                    .setTitle("Cho phép cài bản cập nhật")
                    .setMessage("Android cần bạn bật \"Cho phép từ nguồn này\" cho SPLAYER một lần. Bật xong, quay lại và bấm Cập nhật lần nữa.")
                    .setPositiveButton("Mở cài đặt") { _, _ ->
                        try { Updater.openInstallPermission(this) } catch (e: Throwable) { toast("Không mở được màn hình cấp quyền") }
                    }
                    .setNegativeButton("Hủy", null)
            )
            return
        }
        updating = true
        // Dang phat video/nhac thi tam dung de nhuong bang thong cho viec tai (video chiem het mang -> tai rat lau)
        try { core?.controller?.tvBackground() } catch (e: Throwable) {}
        fun endUpdate() {
            updating = false
            try { core?.controller?.tvForeground() } catch (e: Throwable) {}
        }
        val t0 = SystemClock.elapsedRealtime()
        val dlg = track(
            AlertDialog.Builder(this)
                .setTitle("Đang tải ${info.tag}")
                .setMessage("Đang tải... 0%")
                .setCancelable(false)
                .setNegativeButton("Hủy", null)
        )
        // Bo qua cu bam OK con dang giu tu hop thoai truoc (remote) -> khong tu huy luc vua mo
        dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
            if (SystemClock.elapsedRealtime() - t0 > 2500) Updater.cancelDownload()
        }
        fun fail(msg: String) {
            track(
                AlertDialog.Builder(this)
                    .setTitle("Cập nhật chưa xong")
                    .setMessage(msg)
                    .setPositiveButton("Mở trang tải") { _, _ ->
                        try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.pageUrl))) } catch (e: Throwable) { toast("Không mở được trình duyệt") }
                    }
                    .setNegativeButton("Đóng", null)
            )
        }
        Updater.download(this, url,
            onProgress = { pct -> if (dlg.isShowing) dlg.setMessage(if (pct >= 0) "Đang tải... $pct%" else "Đang tải...") },
            onDone = { file, err ->
                if (dlg.isShowing) dlg.dismiss()
                endUpdate()
                if (file == null) {
                    if (err != "Đã hủy") fail(err)
                } else {
                    // Mo bang cai dat cua Android (tre ngan cho hop thoai tai dong han); dong thoi giu 1 hop thoai "Cai dat" de bam lai neu can
                    root.postDelayed({
                        if (!Updater.install(this, file)) toast("Không mở được trình cài đặt")
                    }, 400)
                    track(
                        AlertDialog.Builder(this)
                            .setTitle("Đã tải xong ${info.tag}")
                            .setMessage("Bảng cài đặt của Android sẽ hiện ra. Nếu không thấy, bấm CÀI ĐẶT.")
                            .setPositiveButton("CÀI ĐẶT") { _, _ ->
                                if (!Updater.install(this, file)) fail("Không mở được trình cài đặt của Android.")
                            }
                            .setNegativeButton("Đóng", null)
                    )
                }
            })
    }

    private fun confirmReset() {
        val c = core ?: return
        track(
            AlertDialog.Builder(this)
                .setTitle("Đặt lại ghép nối?")
                .setMessage("Tất cả điện thoại đã kết nối sẽ bị ngắt. Quét lại mã QR để kết nối.")
                .setPositiveButton("Đặt lại") { _, _ -> c.settings.token = Util.newToken(); updateQr(c) }
                .setNegativeButton("Hủy", null)
        )
    }

    private var exitNoticeShowing = false

    /** Hop thoat chung 4 che do (xem ExitDialog): O LAI, LAM MOI, 3 che do con lai, THOAT APP. BACK = o lai. */
    private fun confirmExit() {
        if (exitNoticeShowing || isFinishing || isDestroyed) return
        exitNoticeShowing = true
        dialogs++
        ExitDialog.show(
            this, if (ytMode) ExitDialog.STUBE else ExitDialog.MUSIC,
            onRefresh = { if (::netBanner.isInitialized) netBanner.doRefresh(false) },
            onSwitch = { id -> switchModeFromExitBox(id) },
            onQuit = {
                try { stopService(Intent(this, KaraokeService::class.java)) } catch (e: Throwable) { }
                try { stopService(Intent(this, vn.savify.skaraoke.KaraokeService::class.java)) } catch (e: Throwable) { }
                finishAndRemoveTask()
            },
            onDismiss = { dialogs--; exitNoticeShowing = false }
        )
    }

    private fun switchModeFromExitBox(id: String) {
        when (id) {
            ExitDialog.MUSIC -> setUiMode(false)
            ExitDialog.STUBE -> setUiMode(true)
            ExitDialog.KARAOKE -> {
                try { core?.controller?.pause() } catch (e: Throwable) { }
                try { startActivity(Intent(this, vn.savify.skaraoke.MainActivity::class.java)) } catch (e: Throwable) { toast("Không mở được chế độ KARAOKE") }
            }
            ExitDialog.STIVI -> {
                try { core?.controller?.pause() } catch (e: Throwable) { }
                try { startActivity(Intent(this, StiviActivity::class.java)) } catch (e: Throwable) { toast("Không mở được chế độ STIVI") }
            }
        }
    }

    override fun onBackPressed() {
        if (ytMode) {
            // Bang goi y tim kiem dang mo: BACK chi dong bang goi y (khong thoat video / trang)
            if (suggestVisible) { stopEditing(true); hideSuggest(); return }
            if (ytWatching) { ytLeaveWatch(true); return }
            if (ytTab != "home") { ytOpenTab("home"); return }
            confirmExit()
            return
        }
        // Dang xem ben trong mot playlist -> BACK quay lai ket qua tim kiem truoc do
        val q = core?.controller?.search?.value?.query ?: ""
        val back = plReturn
        if (SearchService.isSubQuery(q) && plReturnHome) {
            plReturnHome = false
            plReturn = null
            showHome()
            return
        }
        if (SearchService.isSubQuery(q) && back != null) {
            plReturn = null
            tvSearch(back)
            return
        }
        confirmExit()
    }

    // ------------------------------------------------------------------ goi y khi go + lich su tim kiem

    private fun hideSuggest() {
        suggestJob?.cancel()
        suggestSeq++
        suggestVisible = false
        if (::suggestBox.isInitialized) {
            suggestBox.removeAllViews()
            suggestBox.visibility = View.GONE
        }
    }

    /** Focus roi khoi o tim kiem / cac hang goi y (vd xuong luoi ket qua) thi dong bang goi y. */
    private fun onFocusMoved(n: View?) {
        if (!suggestVisible || n == null) return
        if (n === searchEt || n === editBox || n.parent === suggestBox || n.tag == "sugg" || isInSuggest(n)) return
        val bi = barFocus.indexOf(n)
        if (bi in 1..3) return // o tim kiem, nut XOA, nut TIM
        hideSuggest()
    }

    private fun suggestRow(icon: String, text: String, sub: String, onLong: (() -> Unit)? = null, onOk: () -> Unit): View {
        val r = LinearLayout(this)
        r.tag = "sugg"
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(p(20), 0, p(20), 0)
        focusable(r, box(PANEL, 16, 2, BORDER), box(FOCUS_CARD, 16, 4, CYAN))
        r.addView(lbl(icon, 24, MUTED), lin(p(44), -2))
        r.addView(lbl(text, 24, TXT, true, 1), lin(0, -2, 1f, l = 4))
        if (sub.isNotEmpty()) r.addView(lbl(sub, 18, MUTED, false, 1), lin(-2, -2, l = 16))
        r.setOnClickListener { onOk() }
        if (onLong != null) r.setOnLongClickListener { onLong(); true }
        return r
    }

    /** Chon 1 cum tu goi y: dien vao o tim kiem roi tim ngay. */
    private fun pickQuery(q: String) {
        // Bam chip "Tim nhanh" o dau trang: KHONG cuop focus ve o tim kiem (truoc day remote bi ket, khong len lai Mix/Tim nhanh duoc)
        if (searchEt.hasFocus() || suggestVisible) stopEditing(true)
        suppressTextWatch = true
        searchEt.setText(q)
        suppressTextWatch = false
        doTvSearch(q)
    }

    /** Chon 1 bai da nghe / yeu thich ngay trong goi y: them thang vao hang doi (khong can tim). */
    private fun pickVideo(h: SearchHit) {
        stopEditing(true)
        hideSuggest()
        if (ytMode) { ytPlay(h); return }
        addHit(h, false)
    }

    /** Moi lan go chu: hien ngay goi y trong may, roi (sau 0,3 giay ngung go) them goi y cua YouTube. */
    private fun onSearchTyped(text: String) {
        val c = core ?: return
        val t = text.trim()
        val seq = ++suggestSeq
        suggestJob?.cancel()
        val local: LocalSuggest.Result? = if (t.isEmpty()) null else LocalSuggest.match(c.settings.sp, favs, t, 3, 2)
        renderSuggest(t, local, emptyList())
        if (t.length >= 2) {
            suggestJob = scope.launch {
                delay(280)
                val online: List<String> = try {
                    withContext(Dispatchers.IO) { Suggest.online(t) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    emptyList()
                }
                // dang chon trong bang goi y thi khong ve lai (tranh mat vi tri chon)
                if (seq == suggestSeq && !suggestBox.hasFocus()) renderSuggest(t, local, online)
            }
        }
    }

    private fun renderSuggest(t: String, local: LocalSuggest.Result?, online: List<String>) {
        val c = core ?: return
        suggestBox.removeAllViews()
        var rows = 0
        val seen = HashSet<String>()
        fun addRow(v: View) {
            suggestBox.addView(v, lin(-1, p(52), b = 6))
            rows++
        }
        fun queryRow(icon: String, q: String) {
            if (!seen.add(TextNorm.norm(q))) return
            val pin: () -> Unit = { pinCategory(q) }
            addRow(suggestRow(icon, q, "", if (icon == "🕘") pin else null) { pickQuery(q) })
        }
        if (t.isEmpty()) {
            // GOI Y THONG MINH theo thoi quen: the loai hay nghe vao gio nay, ca si hay nghe, cum hay tim,
            // bai hay nghe vao gio nay va bai giong bai dang phat. Chua co thoi quen nao thi khong hien.
            val habitIds = HashSet<String>()
            run {
                val sp = c.settings.sp
                val chips = ArrayList<HabitChip>()
                for (qk in Habits.quickForNow(sp)) {
                    if (seen.add(TextNorm.norm(qk.q))) chips.add(HabitChip("🕒  " + qk.name, true) { pickQuery(qk.q) })
                }
                for (chn in PlayHistory.topChannels(2)) {
                    val nm = chn.first
                    val vid = chn.second
                    if (seen.add(TextNorm.norm(nm))) {
                        chips.add(HabitChip("🎤  $nm", false) {
                            if (searchEt.hasFocus() || suggestVisible) stopEditing(true)
                            hideSuggest()
                            openChannel(SearchHit(vid, nm, nm, 0))
                        })
                    }
                }
                for (q in QueryStats.top(sp, 3, 2)) {
                    if (seen.add(TextNorm.norm(q))) chips.add(HabitChip("🔁  $q", false) { pickQuery(q) })
                }
                val songs = Habits.songsForNow(2, emptySet())
                val cur = c.controller.currentItem()
                val curOk = cur != null && Util.parseVideoId(cur.videoId) == cur.videoId
                if (chips.isNotEmpty() || songs.isNotEmpty() || curOk) {
                    suggestBox.addView(
                        lbl("🧠 Theo thói quen của bạn · ${Habits.slotName()} · OK để chọn", 18, MUTED, true),
                        lin(-2, -2, l = 8, b = 6)
                    )
                    if (chips.isNotEmpty()) {
                        val flow = FlowLayout(this)
                        for (hc in chips.take(6)) {
                            val tv = lbl(hc.label, 22, TXT, true, 1)
                            tv.tag = "sugg"
                            tv.gravity = Gravity.CENTER
                            tv.setPadding(p(22), 0, p(22), 0)
                            focusable(
                                tv,
                                box(if (hc.strong) 0x55FF1744 else BTN, 24, 2, if (hc.strong) RED else BTN_BORDER),
                                box(FOCUS_CARD, 24, 4, CYAN)
                            )
                            tv.setOnClickListener { hc.act() }
                            flow.addView(tv, lin(-2, p(50), r = 10, b = 8))
                        }
                        suggestBox.addView(flow, lin(-1, -2, b = 4))
                    }
                    for (h in songs) {
                        habitIds.add(h.videoId)
                        addRow(suggestRow("🕒", h.title, h.channel) { pickVideo(h) })
                    }
                    if (curOk && cur != null) {
                        val now = SearchHit(cur.videoId, cur.title, cur.channel, cur.durationSec)
                        addRow(suggestRow("🎯", "Giống bài đang phát: ${cur.title}", "") {
                            stopEditing(true)
                            hideSuggest()
                            openRelated(now)
                        })
                    }
                }
            }
            // STUBE: kenh da ghim, bam la xem video cua kenh, giu OK de bo ghim
            if (ytMode && pins.isNotEmpty()) {
                suggestBox.addView(lbl("📌 Kênh đã ghim · giữ OK: bỏ ghim", 18, MUTED, true), lin(-2, -2, l = 8, b = 6))
                for (pn in pins.take(8)) {
                    addRow(suggestRow("📌", pn.name, "", { showPinMenu(pn) }) {
                        if (searchEt.hasFocus() || suggestVisible) stopEditing(true)
                        hideSuggest()
                        ytOpenPin(pn)
                    })
                }
            }
            // bang chu de xo xuong ngay duoi o nhap chu: bam la xem ngay (khong can go)
            // Karaoke BAT (che do MUSIC,KARAOKE): bang chip the loai de hat; TAT thi ve lai bang chip mac dinh
            suggestBox.addView(if (karaokeOn && !ytMode) buildKaraokeChipRow() else buildTopicRow(), lin(-1, -2, b = 4))
            // o tim kiem dang trong: hien cac cum da tim + bai nghe gan day de chon thay vi go
            val qs = SearchHistory.load(c.settings.sp).take(5)
            val rec = PlayHistory.recent(4).filter { it.videoId !in habitIds }.take(2)
            if (qs.isNotEmpty() || rec.isNotEmpty()) {
                suggestBox.addView(lbl("Tìm gần đây · chọn thay vì gõ · giữ OK để ghim thành thể loại", 18, MUTED, true), lin(-2, -2, l = 8, b = 6))
            }
            for (q in qs) queryRow("🕘", q)
            for (e in rec) {
                val h = e.toHit()
                addRow(suggestRow("🎵", h.title, h.channel) { pickVideo(h) })
            }
            // Goi y cho ban: CUNG nguon voi trang Goi y (khong can mang, hien ngay neu da tai san)
            val skipIds = (rec.map { it.videoId } + habitIds).toSet()
            val pg = sharedForYou()
            var fyHits = pg.peek(5, skipIds)
            if (fyHits.isEmpty()) fyHits = HomeFeed.forYou(c.settings.sp, 5, skipIds).map { it.hit }
            suggestBox.addView(
                lbl("✨ Gợi ý cho bạn · OK: thêm vào hàng đợi", 18, MUTED, true),
                lin(-2, -2, l = 8, t = 4, b = 6)
            )
            for (h in fyHits) addRow(suggestRow("✨", h.title, h.channel) { pickVideo(h) })
            addRow(suggestRow("➜", "Xem tất cả gợi ý cho bạn", "") { openForYou() })
            if (fyHits.isEmpty()) loadForYouForSuggest()
            if (qs.isNotEmpty()) {
                addRow(suggestRow("🗑", "Xoá lịch sử tìm kiếm", "") {
                    confirmDanger("XOÁ LỊCH SỬ TÌM KIẾM?", "Các cụm đã tìm", "Danh sách gợi ý khi gõ sẽ trống.", "XOÁ") {
                        SearchHistory.clear(c.settings.sp)
                        hideSuggest()
                        toast("Đã xoá lịch sử tìm kiếm")
                    }
                })
            }
        } else {
            if (local != null) {
                for (h in local.videos) addRow(suggestRow("🎵", h.title, h.channel) { pickVideo(h) })
                for (q in local.queries) queryRow("🕘", q)
            }
            for (q in online) {
                if (rows >= 6) break
                queryRow("🔍", q)
            }
            if (rows > 0) {
                suggestBox.addView(
                    lbl("Bấm BACK để đóng bàn phím, rồi bấm ↓ chọn gợi ý · OK để tìm", 17, MUTED),
                    lin(-2, -2, l = 8, b = 2)
                )
            }
        }
        // Hang cum hay dung: bam la dien them vao o tim (khong can go)
        val phs = android.widget.HorizontalScrollView(this)
        phs.isHorizontalScrollBarEnabled = false
        val prow = LinearLayout(this)
        prow.orientation = LinearLayout.HORIZONTAL
        phs.addView(prow, FrameLayout.LayoutParams(-2, -2))
        val phraseViews = ArrayList<View>()
        PHRASES.forEachIndexed { i, ph ->
            val tv = lbl("+ $ph", 20, TXT, true, 1)
            tv.tag = "sugg"
            tv.gravity = Gravity.CENTER
            tv.setPadding(p(20), 0, p(20), 0)
            focusable(tv, box(BTN, 24, 2, BTN_BORDER), box(FOCUS_CARD, 24, 4, CYAN))
            tv.setOnClickListener { appendPhrase(ph, i) }
            prow.addView(tv, lin(-2, p(44), r = 10))
            phraseViews.add(tv)
        }
        suggestBox.addView(phs, lin(-1, p(50), t = 2))
        if (phraseFocusIdx in phraseViews.indices) {
            val v = phraseViews[phraseFocusIdx]
            phraseFocusIdx = -1
            v.post { v.requestFocus() }
        }
        suggestVisible = true
        suggestBox.visibility = View.VISIBLE
    }

    /** Chua co goi y nao: tai ngam (song song, dung chung nguon) roi ve lai bang goi y neu van dang mo va o tim trong. */
    private fun loadForYouForSuggest() {
        val now = SystemClock.elapsedRealtime()
        if (hotTryAt != 0L && now - hotTryAt < 20_000L) return
        hotTryAt = now
        try {
            sharedForYou().prefetch({
                runOnUiThread {
                    if (suggestVisible && searchEt.text.toString().isBlank() && !suggestBox.hasFocus() && dialogs == 0) renderSuggest("", null, emptyList())
                }
            }, 8)
        } catch (e: Throwable) {
            CrashLog.soft("FORYOU-SUGGEST", e)
        }
    }

    /** Chu de de chon nhanh khi bam o tim kiem: (bieu tuong, ten, tu khoa tim; null = trang Goi y cho ban). */
    private val TOPICS: List<Triple<String, String, String?>> = listOf(
        Triple("✨", "Gợi ý cho bạn", null),
        Triple("🎵", "Âm nhạc", "nhạc hay nhất hiện nay"),
        Triple("🎮", "Game", "game gameplay hay nhất"),
        Triple("📰", "Tin tức", "tin tức mới nhất hôm nay"),
        Triple("⚽", "Thể thao", "thể thao bóng đá highlights"),
        Triple("🔴", "Trực tiếp", "trực tiếp live"),
        Triple("💄", "Làm đẹp", "làm đẹp makeup skincare"),
        Triple("🎓", "Học tập", "học tập bài giảng kiến thức"),
        Triple("🎬", "Phim", "phim hay review"),
        Triple("😂", "Hài", "hài hước vui nhộn"),
        Triple("🍳", "Nấu ăn", "nấu ăn công thức món ngon"),
        Triple("✈", "Du lịch", "du lịch khám phá vlog"),
        Triple("💻", "Công nghệ", "công nghệ review điện thoại máy tính"),
        Triple("👶", "Thiếu nhi", "hoạt hình thiếu nhi"),
        Triple("🚗", "Xe cộ", "xe ô tô xe máy review"),
        Triple("🎙", "Podcast", "podcast hay nhất"),
        Triple("🌿", "Thiên nhiên", "thiên nhiên động vật hoang dã"),
        Triple("💪", "Sức khỏe", "tập thể dục yoga sức khỏe"),
        Triple("🐶", "Thú cưng", "thú cưng chó mèo dễ thương"),
        Triple("🧠", "Khám phá", "khám phá kiến thức thú vị")
    )

    /** Cac chip chu de: tu xuong hang 2, hang 3... khi het cho (khong con nam an tren 1 hang cuon ngang). */
    private fun buildTopicRow(): View {
        val flow = FlowLayout(this)
        for (tp in TOPICS) {
            val tv = lbl(tp.first + "  " + tp.second, 25, TXT, true, 1)
            tv.tag = "sugg"
            tv.gravity = Gravity.CENTER
            tv.setPadding(p(26), 0, p(26), 0)
            val strong = tp.third == null
            focusable(tv, box(if (strong) 0x55FF1744 else BTN, 28, 2, if (strong) RED else BTN_BORDER), box(FOCUS_CARD, 28, 4, CYAN))
            tv.setOnClickListener {
                val q = tp.third
                if (q == null) openForYou() else pickQuery(q)
            }
            flow.addView(tv, lin(-2, p(56), r = 12, b = 10))
        }
        return flow
    }

    /** Chip the loai karaoke: (ten hien thi, tu khoa tim; null = Tat ca, "__sung" = bai da hat). */
    private val KARAOKE_CHIPS: List<Pair<String, String?>> = listOf(
        "Tất Cả" to null, "Đã Hát" to "__sung", "Tone Nam" to "tone nam", "Tone Nữ" to "tone nữ", "Song Ca" to "song ca",
        "Bolero" to "bolero", "Remix" to "remix", "Nhạc Trẻ" to "nhạc trẻ", "Tiền Chiến" to "tiền chiến",
        "Dân Ca" to "dân ca", "Thánh Ca" to "thánh ca", "Mùa Xuân" to "mùa xuân", "Nhạc Vàng" to "nhạc vàng",
        "Trữ Tình" to "trữ tình", "Quê Hương" to "quê hương", "Nhạc Trịnh" to "nhạc Trịnh", "Nhạc Đỏ" to "nhạc đỏ",
        "Cải Lương" to "cải lương", "Nhạc Hoa" to "nhạc Hoa", "Thiếu Nhi" to "thiếu nhi", "Giáng Sinh" to "giáng sinh",
        "Beat Chuẩn" to "beat chuẩn"
    )

    /** Bang chip goi y the loai karaoke (hien khi nut Karaoke BAT va tro vao o tim kiem). */
    private fun buildKaraokeChipRow(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.addView(lbl("🎤 Thể loại karaoke · OK để chọn", 18, MUTED, true), lin(-2, -2, l = 8, b = 6))
        val flow = FlowLayout(this)
        for (kc in KARAOKE_CHIPS) {
            val tv = lbl(kc.first, 25, TXT, true, 1)
            tv.tag = "sugg"
            tv.gravity = Gravity.CENTER
            tv.setPadding(p(26), 0, p(26), 0)
            val strong = kc.second == null || kc.second == "__sung"
            focusable(tv, box(if (strong) 0x55FF1744 else BTN, 28, 2, if (strong) RED else BTN_BORDER), box(FOCUS_CARD, 28, 4, CYAN))
            tv.setOnClickListener {
                when (kc.second) {
                    "__sung" -> { stopEditing(true); hideSuggest(); showPlayedLog() }
                    null -> pickQuery("karaoke")
                    else -> pickQuery(kc.second!!)
                }
            }
            flow.addView(tv, lin(-2, p(56), r = 12, b = 10))
        }
        wrap.addView(flow, lin(-1, -2))
        return wrap
    }

    private val PHRASES = listOf("nhạc", "remix", "karaoke", "lyrics", "beat", "mới nhất", "không lời", "playlist")
    private var phraseFocusIdx = -1

    /** Bam cum co san: noi them vao cuoi o tim kiem, giu vi tri chon tren cum do de bam tiep. */
    private fun appendPhrase(ph: String, idx: Int) {
        val cur = searchEt.text.toString().trim()
        val nt = if (cur.isEmpty()) ph else "$cur $ph"
        suppressTextWatch = true
        searchEt.setText(nt)
        searchEt.setSelection(nt.length)
        suppressTextWatch = false
        phraseFocusIdx = idx
        onSearchTyped(nt)
    }

    /** Giu OK tren mot cum da tim: ghim thanh the loai (nam trong Danh Muc). */
    private fun pinCategory(q: String) {
        val c = core ?: return
        val clean = Cats.clean(q, 100)
        if (clean.isEmpty()) return
        if (cats.any { it.q.equals(clean, true) || it.name.equals(clean, true) }) {
            toast("“$clean” đã có trong Danh Mục")
            return
        }
        cats.add(Cat(Cats.clean(clean, 40), clean, true))
        Cats.save(c.settings.sp, cats)
        renderCats()
        toast("Đã ghim “$clean” vào Danh Mục")
    }

    private fun menuSheet(title: String, items: List<Pair<String, () -> Unit>>) {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(title, 22, MUTED, false, 2), lin(-1, -2, b = 14))
        var dlg: AlertDialog? = null
        for (it2 in items) {
            val b = sheetBtn(it2.first, false) {
                dlg?.dismiss()
                it2.second()
            }
            body.addView(b, lin(-1, p(56), t = 10))
        }
        dlg = showSheet(body, 560)
        body.getChildAt(1)?.post { body.getChildAt(1).requestFocus() }
    }

    private fun showQuickMenu(qc: Quick) {
        val c = core ?: return
        menuSheet(
            "Tìm nhanh: ${qc.name}",
            listOf(
                Pair("🗑  Xoá chip “${qc.name}”") {
                    val l = QuickChips.load(c.settings.sp)
                    l.removeAll { it.name == qc.name && it.q == qc.q }
                    QuickChips.save(c.settings.sp, l)
                    ensureHomeHead()
                    if (homeMode) renderHome()
                },
                Pair("↺  Khôi phục chip mặc định") {
                    QuickChips.reset(c.settings.sp)
                    ensureHomeHead()
                    if (homeMode) renderHome()
                }
            )
        )
    }

    private fun showQueryChipMenu(q: String) {
        val c = core ?: return
        menuSheet(
            "Cụm đã tìm: $q",
            listOf(
                Pair("📌  Ghim thành thể loại (Danh Mục)") { pinCategory(q) },
                Pair("⚡  Thêm vào Tìm nhanh") {
                    val l = QuickChips.load(c.settings.sp)
                    if (l.none { it.q.equals(q, true) }) l.add(Quick(Cats.clean(q, 24), q))
                    QuickChips.save(c.settings.sp, l)
                    ensureHomeHead()
                    if (homeMode) renderHome()
                }
            )
        )
    }

    /** "Bai giong bai nay": hien danh sach bai lien quan de chon tiep (BACK quay lai noi truoc do). */
    private fun openRelated(h: SearchHit) {
        val c = core ?: return
        if (ytMode && !h.videoId.startsWith("local:")) {
            SearchService.setTitle("rel:" + h.videoId, h.title)
            ytRunSearch("rel:" + h.videoId, true)
            return
        }
        if (h.videoId.startsWith("local:")) {
            toast("Bài trong máy không có bài giống")
            return
        }
        val cur = c.controller.search.value.query
        if (!SearchService.isSubQuery(cur)) {
            plReturn = cur.takeIf { it.isNotEmpty() }
            plReturnHome = homeMode
        }
        SearchService.setTitle("rel:" + h.videoId, h.title)
        tvSearch("rel:" + h.videoId)
    }

    /** O tron co anh (lay anh bai gan nhat cua kenh): OK = mo tat ca video cua kenh. */
    private fun channelCircle(name: String, videoId: String): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(p(8), p(8), p(8), p(6))
        focusable(col, box(Color.TRANSPARENT, 22), box(FOCUS_CARD, 22, 4, CYAN))
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        val circle = GradientDrawable()
        circle.shape = GradientDrawable.OVAL
        circle.setColor(THUMB)
        iv.background = circle
        iv.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        iv.clipToOutline = true
        col.addView(iv, lin(p(104), p(104)))
        val nm = lbl(name, 18, TXT, true, 1)
        nm.gravity = Gravity.CENTER
        col.addView(nm, lin(p(128), -2, t = 6))
        Img.load(iv, Util.thumb(videoId))
        col.setOnClickListener { openChannel(SearchHit(videoId, "", name, 0)) }
        return col
    }

    // ------------------------------------------------------------------ trang chu (nghe gan day / nghe nhieu / bai moi)

    private fun hasHomeContent(c: Core): Boolean =
        PlayHistory.size() > 0 || favs.isNotEmpty() || favChannels.isNotEmpty() || Subs.load(c.settings.sp).isNotEmpty()

    private fun leaveHomeMode() {
        if (!homeMode) return
        homeMode = false
        homeForYouOnly = false
        homePager = null
        homeRelBox = null
        homeMore = null
        homeJob?.cancel()
        homeToken++
        shownQuery = ""; shownCount = 0; shownFirst = null
        gridBox.removeAllViews()
        cardViews.clear()
    }

    /** Dau trang co dinh: nut "Mix cua toi" + hang chip "Tim nhanh" (chu to). Chi ve lai khi danh sach chip doi. */
    private fun ensureHomeHead() {
        val c = core ?: return
        if (!::homeHead.isInitialized) return
        val sp = c.settings.sp
        val ordered = TimeHabits.order(sp, QuickChips.load(sp))
        val quick = ordered.first
        val promoted = ordered.second
        val sig = quick.joinToString("|") { it.name + "=" + it.q } + "#" + promoted.joinToString(",")
        if (sig == homeHeadSig && homeHead.childCount > 0) return
        homeHeadSig = sig
        val hadFocus = homeHead.hasFocus()
        // nho chip dang chon (theo ten) de dung lai dung chip do sau khi hang chip doi thu tu (khong nhay ve Mix)
        val focusedName = (currentFocus?.takeIf { homeChips.contains(it) }?.tag as? String)
        val focusedMix = currentFocus != null && currentFocus === homeHeadMix
        val focusedFy = currentFocus != null && currentFocus === homeHeadFy
        homeHead.removeAllViews()
        homeChips.clear()
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        val mixHome = lbl("🔀  Mix của tôi · phát ngẫu nhiên các bài hay nghe", 26, Color.WHITE, true, 1)
        mixHome.gravity = Gravity.CENTER
        mixHome.setPadding(p(12), 0, p(12), 0)
        focusable(mixHome, box(0xFF5E35B1.toInt(), 24), box(0xFF5E35B1.toInt(), 24, 4, CYAN))
        mixHome.setOnClickListener { playMyMix() }
        top.addView(mixHome, lin(0, p(64), 1f))
        // Nut Goi y cho ban (ben phai Mix cua toi): bam la nhay toi phan goi y
        val fyHome = lbl("✨  Gợi ý cho bạn", 26, Color.WHITE, true, 1)
        fyHome.gravity = Gravity.CENTER
        fyHome.setPadding(p(24), 0, p(24), 0)
        focusable(fyHome, box(0xFFC62828.toInt(), 24), box(0xFFC62828.toInt(), 24, 4, CYAN))
        fyHome.setOnClickListener { openForYou() }
        top.addView(fyHome, lin(-2, p(64), l = 12))
        homeHead.addView(top, lin(-1, p(64), t = 6, b = 10))
        homeHeadMix = mixHome
        homeHeadFy = fyHome
        val sc2 = android.widget.HorizontalScrollView(this)
        sc2.isHorizontalScrollBarEnabled = false
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        sc2.addView(r, FrameLayout.LayoutParams(-2, -2))
        fun chip(name: String, text: String, onLong: (() -> Unit)?, onOk: () -> Unit) {
            val tv = lbl(text, 28, TXT, true, 1)
            tv.gravity = Gravity.CENTER
            tv.setPadding(p(28), 0, p(28), 0)
            tv.maxWidth = p(520)
            tv.tag = name
            focusable(tv, box(PANEL, 28, 2, BORDER), box(FOCUS_CARD, 28, 4, CYAN))
            tv.setOnClickListener { onOk() }
            if (onLong != null) tv.setOnLongClickListener { onLong(); true }
            r.addView(tv, lin(-2, p(64), r = 14))
            homeChips.add(tv)
        }
        for (qc in quick) chip(qc.name, (if (qc.name in promoted) "🕒  " else "⚡  ") + qc.name, { showQuickMenu(qc) }) { pickQuery(qc.q) }
        if (quick.isEmpty()) chip("\u0000reset", "↺  Khôi phục Tìm nhanh", null) {
            QuickChips.reset(sp)
            ensureHomeHead()
            if (homeMode) renderHome()
        }
        homeHead.addView(sc2, lin(-1, p(76), b = 6))
        if (hadFocus) {
            val tgt: View = when {
                focusedMix -> mixHome
                focusedFy -> fyHome
                focusedName != null -> homeChips.firstOrNull { it.tag == focusedName } ?: mixHome
                else -> mixHome
            }
            tgt.post { tgt.requestFocus() }
        }
    }

    /** Chip "Gợi ý cho bạn" trong bảng tìm kiếm: trang riêng chỉ có danh sách gợi ý, cuộn mãi không hết. */
    private fun showForYou() {
        stopEditing(false)
        showHome(forYouOnly = true)
    }

    /** Nguon goi y dung chung (tao lai sau 20 phut hoac khi lam moi / xoa lich su). */
    private fun sharedForYou(): HomeFeed.ForYouPager {
        val c = core
        val cur = forYouPager
        if (cur != null && SystemClock.elapsedRealtime() - forYouAtRt < 20 * 60_000L) return cur
        val sp = c!!.settings.sp
        val np = HomeFeed.ForYouPager(sp, ArrayList(favChannels))
        forYouPager = np
        forYouAtRt = SystemClock.elapsedRealtime()
        return np
    }
    private var forYouAtRt = 0L

    private fun resetForYou() {
        forYouPager = null
        forYouAtRt = 0L
    }

    /** Tai san goi y ngam (khong cho UI) de luc bam vao la co ngay. */
    private fun warmForYou() {
        if (core == null) return
        try { sharedForYou().prefetch(null) } catch (e: Throwable) { CrashLog.soft("FORYOU-WARM", e) }
    }

    /**
     * MOT cach vao \"Goi y cho ban\" cho moi cho (chip Goi y trong bang tim kiem, nut ben phai Mix cua toi o dau trang va o hang nut tron):
     * dang o Trang chu thi nhay thang toi phan goi y; o cho khac thi mo trang Goi y.
     */
    private fun openForYou() {
        if (core == null) return
        hideSuggest()
        if (homeMode) jumpToForYou() else showForYou()
    }

    private fun jumpToForYou() {
        val lab = homeRelLabel ?: return
        val box = homeRelBox
        stopEditing(false)
        gridScroll.post {
            gridScroll.scrollTo(0, if (homeForYouOnly) 0 else maxOf(0, lab.top - p(4)))
            val first = (box?.getChildAt(0) as? ViewGroup)?.getChildAt(0)
            val tgt: View? = if (first != null && first.isFocusable) first else homeMoreBtn
            tgt?.requestFocus()
        }
    }

    private fun showHome(forYouOnly: Boolean = false) {
        val c = core ?: return
        searchJob?.cancel()
        hideSuggest()
        hideFilterBar()
        if (favMode) leaveFavMode()
        homeMode = true
        homeForYouOnly = forYouOnly
        homeSearchQuery = c.controller.search.value.query
        selCat = -1
        renderCats()
        renderHome()
    }

    private fun hideSection(sec: Pair<TextView, LinearLayout>) {
        sec.first.visibility = View.GONE
        sec.second.visibility = View.GONE
    }

    private fun renderHome() {
        val c = core ?: return
        homeJob?.cancel()
        val token = ++homeToken
        val sp = c.settings.sp
        gridBox.removeAllViews()
        cardViews.clear()
        moreView = null
        shownQuery = "\u0000home"; shownCount = -1; shownFirst = null
        status.text = if (homeForYouOnly) "Gợi ý cho bạn · OK: thêm vào hàng đợi · giữ OK: menu · cuộn xuống xem tiếp, không giới hạn"
            else "Trang chủ · OK: thêm vào hàng đợi · giữ OK: menu"
        val cols = effCols()
        var idx = 0
        val shownIds = HashSet<String>()
        var firstChip: View? = null

        fun fillRows(box: LinearLayout, hits: List<SearchHit>, nCols: Int = cols) {
            val cw = calcCardWFor(nCols)
            var i = 0
            while (i < hits.size) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                for (k in 0 until nCols) {
                    val j = i + k
                    if (j < hits.size) {
                        val cv = makeCard(hits[j], idx, nCols)
                        idx++
                        row.addView(cv, lin(cw, -2, r = if (k < nCols - 1) 14 else 0))
                        cardViews.add(cv)
                    } else row.addView(View(this), lin(cw, 1))
                }
                box.addView(row, lin(-1, -2, b = 14))
                i += nCols
            }
        }

        fun clearBox(box: LinearLayout) {
            for (r in 0 until box.childCount) {
                val row = box.getChildAt(r) as? ViewGroup ?: continue
                for (k in 0 until row.childCount) cardViews.remove(row.getChildAt(k))
            }
            box.removeAllViews()
        }

        fun section(title: String): Pair<TextView, LinearLayout> {
            val lab = lbl(title, 26, TXT, true, 1)
            lab.setPadding(p(8), 0, 0, 0)
            gridBox.addView(lab, lin(-1, -2, t = 6, b = 8))
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            gridBox.addView(box, lin(-1, -2))
            return Pair(lab, box)
        }

        ensureHomeHead()
        homeHead.visibility = View.VISIBLE
        firstChip = homeHeadMix

        val favChSnap = ArrayList(favChannels)
        if (!homeForYouOnly) {
        // Hang o tron: ca si / kenh hay nghe (tu lich su nghe + kenh yeu thich)
        val chans = ArrayList<Pair<String, String>>()
        val seenCh = HashSet<String>()
        for (f in favChannels) if (seenCh.add(TextNorm.norm(f.name))) chans.add(Pair(f.name, f.videoId))
        for (ch in PlayHistory.topChannels(12)) if (seenCh.add(TextNorm.norm(ch.first))) chans.add(ch)
        if (chans.isNotEmpty()) {
            val chLab = lbl("🎤  Ca sĩ / kênh bạn hay nghe", 26, TXT, true, 1)
            chLab.setPadding(p(8), 0, 0, 0)
            gridBox.addView(chLab, lin(-1, -2, t = 2, b = 6))
            val hs2 = android.widget.HorizontalScrollView(this)
            hs2.isHorizontalScrollBarEnabled = false
            val circRow = LinearLayout(this)
            circRow.orientation = LinearLayout.HORIZONTAL
            hs2.addView(circRow, FrameLayout.LayoutParams(-2, -2))
            for (ch in chans.take(12)) circRow.addView(channelCircle(ch.first, ch.second), lin(p(144), -2, r = 8))
            gridBox.addView(hs2, lin(-1, -2, b = 12))
        }

        val recent = PlayHistory.recent(cols * 2)
        if (recent.isNotEmpty()) {
            val hits = recent.map { it.toHit() }
            for (h in hits) shownIds.add(h.videoId)
            fillRows(section("🕘  Nghe gần đây").second, hits)
        }
        val top = PlayHistory.top(cols * 2, 2, shownIds)
        if (top.isNotEmpty()) {
            val hits = top.map { it.toHit() }
            for (h in hits) shownIds.add(h.videoId)
            fillRows(section("🔥  Nghe nhiều nhất").second, hits)
        }
        val feedTitle = "🆕  Bài mới từ kênh bạn đăng ký"
        val feedSec = section(feedTitle)
        val hasFeed = HomeFeed.hasFeedSources(sp, favChSnap)
        if (!hasFeed) hideSection(feedSec)

        // Nut cuoi trang
        fun footBtn(text: String, act: () -> Unit): TextView {
            val b = lbl(text, 22, TXT, true, 1)
            b.gravity = Gravity.CENTER
            focusable(b, box(PANEL, 20, 2, BORDER), box(FOCUS_CARD, 20, 4, CYAN))
            b.setOnClickListener { act() }
            return b
        }
        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.addView(footBtn("📥  Nhập lịch sử YouTube") { pickTakeout() }, lin(0, p(60), 1f, r = 12))
        foot.addView(footBtn("↻  Làm mới") {
            HomeFeed.clearCache(sp)
            resetForYou()
            renderHome()
        }, lin(0, p(60), 1f, r = 12))
        foot.addView(footBtn("🗑  Xoá lịch sử nghe") {
            confirmDanger("XOÁ LỊCH SỬ NGHE?", "Nghe gần đây & nghe nhiều", "Không ảnh hưởng Yêu thích và danh sách phát đã lưu.", "XOÁ") {
                PlayHistory.clear()
                HomeFeed.clearCache(sp)
                resetForYou()
                toast("Đã xoá lịch sử nghe")
                if (homeMode) renderHome()
            }
        }, lin(0, p(60), 1f))
        gridBox.addView(foot, lin(-1, -2, t = 8, b = 6))
        val blockedN = Blocked.all().size
        if (blockedN > 0) {
            gridBox.addView(footBtn("🚫  Danh sách tránh ($blockedN) · bỏ chặn bài / kênh") { showBlockedList() }, lin(-1, p(60), b = 6))
        }
        gridBox.addView(
            lbl("Mẹo: trên điện thoại mở Menu ☰ → “Nhập lịch sử YouTube” để gửi file Takeout lên TV (xem HUONG_DAN.md).", 18, MUTED, false, 2),
            lin(-1, -2, l = 8, b = 12)
        )

        // Phan can mang (bai moi tu kenh, goi y lien quan) tai ngam, hien khi xong
        suspend fun loadSection(
            sec: Pair<TextView, LinearLayout>, title: String, cached: HomeFeed.Cached?, maxN: Int,
            fetch: ((List<SearchHit>) -> Unit) -> List<SearchHit>
        ) {
            fun show(hits: List<SearchHit>) {
                val l = hits.filter { it.videoId !in shownIds && !Blocked.isBlocked(it) }.distinctBy { it.videoId }.take(maxN)
                // dang chon trong muc nay thi khong ve lai, tranh mat vi tri chon
                if (l.isNotEmpty() && !sec.second.hasFocus()) {
                    clearBox(sec.second)
                    fillRows(sec.second, l)
                }
            }
            if (cached != null) show(cached.hits)
            if (cached != null && cached.fresh()) {
                if (sec.second.childCount == 0) hideSection(sec)
                return
            }
            sec.first.text = "$title · đang cập nhật…"
            val acc = ArrayList<SearchHit>()
            val fresh = withContext(Dispatchers.IO) {
                fetch { part ->
                    if (cached == null) runOnUiThread {
                        if (token == homeToken) {
                            acc.addAll(part)
                            show(acc)
                        }
                    }
                }
            }
            if (token != homeToken) return
            sec.first.text = title
            show(fresh)
            if (sec.second.childCount == 0) hideSection(sec)
        }

        homeJob = scope.launch {
            if (hasFeed) launch {
                try {
                    loadSection(feedSec, feedTitle, HomeFeed.cachedFeed(sp), cols * 3) { onPart ->
                        HomeFeed.buildFeed(sp, favChSnap, onPart)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    CrashLog.soft("HOME-FEED", e)
                    if (token == homeToken && feedSec.second.childCount == 0) hideSection(feedSec)
                }
            }
        }
        }

        // ---- "Goi y cho ban": danh sach KHONG GIOI HAN, MOT nguon dung chung (ForYouPager), thumbnail to ----
        val fyCols = forYouCols()
        val relTitle = "✨  Gợi ý cho bạn · video hot, kênh đăng ký, bài hay xem · cuộn xuống xem mãi"
        val relSec = section(relTitle)
        homeRelBox = relSec.second
        homeRelLabel = relSec.first
        val pager = sharedForYou()
        pager.markSeen(shownIds)
        homePager = pager
        var pending = ArrayList<SearchHit>()
        var relLoading = false
        // nut "Tai them" ngay duoi danh sach: toi day (hoac bam OK) la tu tai them, khong bao gio het
        val moreBtn = lbl("⬇  Tải thêm video", 26, TXT, true, 1)
        moreBtn.gravity = Gravity.CENTER
        focusable(moreBtn, box(PANEL, 24, 2, BORDER), box(FOCUS_CARD, 24, 4, CYAN))
        moreBtn.setOnClickListener { homeMore?.invoke() }
        moreBtn.setOnFocusChangeListener { _, f -> if (f) homeMore?.invoke() }
        gridBox.addView(moreBtn, lin(-1, p(64), t = 4, b = 12))
        homeMoreBtn = moreBtn
        fun appendRel(hits: List<SearchHit>, flush: Boolean) {
            val all = ArrayList<SearchHit>(pending)
            all.addAll(hits)
            val take = if (flush) all.size else (all.size / fyCols) * fyCols
            if (take > 0) fillRows(relSec.second, ArrayList(all.subList(0, take)), fyCols)
            pending = ArrayList(all.subList(take, all.size))
        }
        val loadMore: () -> Unit = {
            if (!relLoading && token == homeToken) {
                relLoading = true
                relSec.first.text = "$relTitle · đang tải thêm…"
                moreBtn.text = "⏳  Đang tải thêm…"
                scope.launch {
                    val hits: List<SearchHit> = try {
                        withContext(Dispatchers.IO) { pager.next(fyCols * 3) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        CrashLog.soft("HOME-REL", e)
                        emptyList()
                    }
                    if (token != homeToken) return@launch
                    relLoading = false
                    relSec.first.text = relTitle
                    moreBtn.text = "⬇  Tải thêm video"
                    val rowsBefore = relSec.second.childCount
                    appendRel(hits, hits.isEmpty())
                    if (moreBtn.hasFocus() && relSec.second.childCount > rowsBefore) {
                        // dang dung o nut "Tai them" -> nhay toi bai moi dau tien
                        (relSec.second.getChildAt(rowsBefore) as? ViewGroup)?.getChildAt(0)?.requestFocus()
                    }
                    if (hits.isEmpty() && relSec.second.childCount == 0) {
                        relSec.first.text = "✨  Gợi ý cho bạn · chưa tải được, bấm OK ở nút Tải thêm để thử lại"
                    }
                    // chua them duoc hang nao (con le) hoac man hinh chua day thi tai tiep ngay
                    if (hits.isNotEmpty() && (relSec.second.childCount == rowsBefore || relSec.second.childCount < 3)) homeMore?.invoke()
                }
            }
        }
        homeMore = loadMore
        // ve lai NGAY cac video da hien truoc do (doi trang qua lai khong phai tai lai), roi moi tai them
        val replay = pager.deliveredSnapshot().filter { it.videoId !in shownIds && !Blocked.isBlocked(it) }.take(30)
        if (replay.isNotEmpty()) appendRel(replay, false)
        else HomeFeed.cachedRelated(sp)?.let { cached ->
            val l = pager.adopt(cached.hits)
            if (l.isNotEmpty()) appendRel(l, false)
        }
        loadMore()

        // vua bam Trang chu: con tro nam tren "Mix cua toi"
        if (!fullscreen && !holdingQueueBtn()) {
            val target: View? = firstChip
            target?.post { target.requestFocus() }
        }
    }

    /** "Mix cua toi": 1 bam = thay hang doi bang ~60 bai hay nghe (nghe nhieu uu tien hon) xao tron, phat ngay. */
    /** ~60 bai hay nghe (nghe nhieu uu tien hon), xao tron. Rong neu chua co lich su / yeu thich. */
    private fun buildMixList(): List<SearchHit> {
        val w = HashMap<String, Double>()
        val hit = HashMap<String, SearchHit>()
        for (e in PlayHistory.all()) {
            if (e.title.isBlank() || Blocked.isBlocked(e.toHit())) continue
            hit[e.videoId] = e.toHit()
            w[e.videoId] = (e.total + 1).toDouble()
        }
        for (h in favs) {
            if (h.kind != "video" || Blocked.isBlocked(h)) continue
            if (!hit.containsKey(h.videoId)) hit[h.videoId] = h
            w[h.videoId] = (w[h.videoId] ?: 0.0) + 2.0
        }
        // lay mau co trong so khong lap: khoa = random^(1/trong so), bai nghe nhieu co khoa lon hon
        return hit.keys.sortedByDescending { Math.pow(Math.random(), 1.0 / (w[it] ?: 1.0)) }
            .take(60).mapNotNull { hit[it] }
    }

    private val randomRecent = LinkedHashSet<String>()

    /** Lo bai ngau nhien theo thoi quen nghe (lich su + yeu thich). It bai (<25) thi them bai MOI tuong tu (lien quan toi bai hay nghe); chua co gi thi lay thinh hanh. */
    private suspend fun randomBatch(): List<SearchHit> {
        val c = core ?: return emptyList()
        val base = withContext(Dispatchers.Main) { buildMixList() }
        val out = ArrayList<SearchHit>(base)
        suspend fun addRelated(seeds: List<SearchHit>) {
            for (sd in seeds) {
                val rel: List<SearchHit> = try {
                    withContext(Dispatchers.IO) { SearchService.related(sd.videoId, 15) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    emptyList()
                }
                for (r in rel) {
                    if (r.kind != "video" || Blocked.isBlocked(r)) continue
                    if (r.durationSec != 0 && r.durationSec !in 90..1200) continue
                    if (out.none { it.videoId == r.videoId }) out.add(r)
                }
            }
        }
        if (base.isEmpty()) {
            val hot: List<SearchHit> = try {
                withContext(Dispatchers.IO) { HomeFeed.hotVideos(c.settings.sp) }.filter { it.kind == "video" && !Blocked.isBlocked(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emptyList()
            }
            out.addAll(hot)
            addRelated(hot.shuffled().take(3))
        } else if (base.size < 25) {
            addRelated(base.shuffled().take(5))
        }
        var res: List<SearchHit> = out.distinctBy { it.videoId }
        if (base.size < 25) res = res.shuffled()
        val fresh = res.filter { it.videoId !in randomRecent }
        if (fresh.size >= 5) res = fresh
        for (h in res.take(30)) randomRecent.add(h.videoId)
        while (randomRecent.size > 120) randomRecent.remove(randomRecent.first())
        return res
    }

    /** Nut xuc xac (MUSIC): phat ngau nhien nhu STUBE Old, KHONG tao hang doi; bai phat van vao lich su "Bai da phat". */
    private fun startRandomPlay() {
        val c = core ?: return
        scope.launch {
            val list = randomBatch()
            if (list.isEmpty()) { toast("Chưa có bài để phát ngẫu nhiên"); return@launch }
            stopChannelLoop()
            for (x in list.take(3)) Resolver.prefetch(x.videoId, c.settings.maxHeight)
            val n = c.controller.startRandom(list) { randomBatch() }
            toast(if (n > 0) "Phát ngẫu nhiên" else "Không phát ngẫu nhiên được")
        }
    }

    private fun playMyMix() {
        val c = core ?: return
        val picked = buildMixList()
        if (picked.isEmpty()) {
            toast("Chưa có bài hay nghe. Nghe vài bài, thả tim bài thích hoặc nhập lịch sử YouTube trước nhé")
            return
        }
        val n = c.controller.replaceAndPlay(picked, "TV")
        toast(if (n > 0) "Mix của tôi: $n bài ngẫu nhiên" else "Không tạo được Mix")
    }

    // ---- STUBE: phat ngau nhien / phat lien tuc 1 kenh

    private var ytFsMix = false            // dang xem toan man hinh do tu bat ngau nhien: BACK 1 lan ve man hinh tim kiem
    private var chanLoopJob: Job? = null
    private var chanLoopName: String? = null

    private fun stopChannelLoop() {
        chanLoopJob?.cancel()
        chanLoopJob = null
        chanLoopName = null
    }

    /** Nut phat ngau nhien (Old): phat Mix ngau nhien, xem toan man hinh. Khong co lich su thi lay video thinh hanh. */
    private fun ytStartRandom(first: SearchHit? = null) {
        val c = core ?: return
        stopChannelLoop()
        scope.launch {
            var list: List<SearchHit> = buildMixList()
            if (list.isEmpty()) {
                list = try {
                    withContext(Dispatchers.IO) { HomeFeed.hotVideos(c.settings.sp) }.filter { it.kind == "video" && !Blocked.isBlocked(it) }.shuffled().take(40)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    emptyList()
                }
            }
            if (first != null) list = listOf(first) + list.filter { it.videoId != first.videoId }
            if (list.isEmpty()) { toast("Chưa có video để phát ngẫu nhiên"); return@launch }
            for (x in list.take(3)) Resolver.prefetch(x.videoId, c.settings.maxHeight)   // giai ma san ngay, song song
            val n = c.controller.replaceAndPlay(list, "TV")
            if (n <= 0) { toast("Không phát ngẫu nhiên được"); return@launch }
            val h = list[0]
            if (!ytWatching) ytReturnFocus = currentFocus
            ytPlayAt = SystemClock.elapsedRealtime()
            ytLastCur = h.videoId
            hideSuggest()
            ytEnterWatch(h)
            ytLoadRelatedLater(h)
            toast("🔀 Phát ngẫu nhiên")
            if (!ytOld()) return@launch
            ytFsMix = true
            repeat(40) {
                delay(500)
                if (!ytFsMix) return@launch
                if (c.controller.ui.value.state == PState.PLAYING) { enterFullscreen(); return@launch }
            }
            ytFsMix = false
        }
    }

    /** Menu: phat chinh bai nay roi cac bai cua CHINH kenh do, lien tuc khong dung (het thi lap lai, xao tron). */
    private fun playChannelLoop(h: SearchHit) {
        val c = core ?: return
        if (h.channel.isBlank() || h.videoId.startsWith("local:")) { toast("Không biết kênh của video này"); return }
        stopChannelLoop()
        chanLoopName = h.channel
        toast("Phát liên tục kênh “${h.channel.take(30)}”")
        if (ytMode) ytPlay(h) else playNowItem(h.videoId, h.title, h.channel, h.durationSec)
        val job = scope.launch {
            val all = ArrayList<SearchHit>()
            try {
                var page = 0
                while (page < 8) {
                    val r = withContext(Dispatchers.IO) { SearchService.search("ch:" + h.videoId, page, false) }
                    all.addAll(r.first)
                    if (!r.second) break
                    page++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
            }
            val vids = all.filter { it.kind == "video" && it.durationSec !in 1..70 && !Blocked.isBlocked(it) }.distinctBy { it.videoId }
            if (vids.size < 2) { toast("Không tải được video của kênh này"); chanLoopName = null; return@launch }
            c.controller.clearQueue()
            c.controller.addMany(vids.filter { it.videoId != h.videoId }.take(100), "TV")
            while (isActive) {
                delay(10_000)
                val cur = c.controller.currentItem()
                if (cur != null && !cur.channel.equals(h.channel, true)) break   // nguoi dung chon video kenh khac -> thoi lap
                if (c.controller.queueSize() <= 3) c.controller.addMany(vids.shuffled().take(60), "TV")
            }
            chanLoopName = null
        }
        chanLoopJob = job
    }

    // ------------------------------------------------------------------ nhap lich su YouTube (Google Takeout) tren TV

    private fun pickTakeout() {
        pauseForPicker()
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        try {
            startActivityForResult(i, REQ_PICK_TAKEOUT)
        } catch (e: Exception) {
            toast("TV này chưa hỗ trợ chọn file. Dùng điện thoại: Menu ☰ → Nhập lịch sử YouTube")
            resumeAfterVoice()
        }
    }

    private fun importTakeoutUri(u: android.net.Uri) {
        val c = core ?: return
        Toast.makeText(this, "Đang đọc file lịch sử…", Toast.LENGTH_LONG).show()
        val name = u.lastPathSegment ?: "file"
        scope.launch {
            val msg: String = withContext(Dispatchers.IO) {
                try {
                    val res = TakeoutResult()
                    val ins = contentResolver.openInputStream(u) ?: throw java.io.IOException("không mở được file")
                    ins.use { Takeout.parse(name, it, res) }
                    Takeout.apply(c.settings.sp, res).message
                } catch (e: Throwable) {
                    "Không đọc được file: " + (e.message ?: e.javaClass.simpleName).take(100)
                }
            }
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            if (homeMode && dialogs == 0) renderHome()
        }
    }

    // ------------------------------------------------------------------ phim remote TV

    private fun isMediaKey(k: Int) = k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY ||
        k == KeyEvent.KEYCODE_MEDIA_PAUSE || k == KeyEvent.KEYCODE_MEDIA_NEXT

    /** Moi phim bam tren remote TV = "co dieu khien": tinh lai 5 giay, dang toan man hinh thi thu nho ngay. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        // F5 / REFRESH / giu OK khi mat mang: tai lai nhanh (xem NetBanner)
        if (::netBanner.isInitialized && netBanner.handleKey(e)) return true
        // Phim VOL +/- tren remote TV: doi am luong app (= am luong he thong), hien thanh am luong, khong thu nho man hinh.
        if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val c = core
            if (c != null) {
                if (e.action == KeyEvent.ACTION_DOWN) {
                    c.controller.changeVolume(if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP) 5 else -5)
                }
                return true
            }
        }
        if (isBlackout()) {
            // Phim play/pause/next van dieu khien nhac, khong lam hien man hinh; phim khac: hien lai giao dien
            if (isMediaKey(e.keyCode)) return super.dispatchKeyEvent(e)
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) blackoutOff()
            return true
        }
        // Vong nut nhanh: CH- / CH+ mo; dang mo thi mui ten chon nut theo huong, OK bam, Back / CH± dong
        if (quickBarOpen()) {
            val k = e.keyCode
            val dir: IntArray? = when (k) {
                KeyEvent.KEYCODE_DPAD_UP -> intArrayOf(0, -1)
                KeyEvent.KEYCODE_DPAD_DOWN -> intArrayOf(0, 1)
                KeyEvent.KEYCODE_DPAD_LEFT -> intArrayOf(-1, 0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> intArrayOf(1, 0)
                else -> null
            }
            if (dir != null || k == KeyEvent.KEYCODE_BACK || isQuickKey(k)) {
                if (e.action == KeyEvent.ACTION_DOWN) {
                    lastControlAt = SystemClock.elapsedRealtime()
                    rearmQuickBar()
                    if (dir != null) radialMove(dir[0], dir[1]) else if (e.repeatCount == 0) hideQuickBar(true)
                }
                return true
            }
            if (e.action == KeyEvent.ACTION_DOWN) { lastControlAt = SystemClock.elapsedRealtime(); rearmQuickBar() }
            return super.dispatchKeyEvent(e)
        }
        if (isQuickKey(e.keyCode) && dialogs == 0) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                lastControlAt = SystemClock.elapsedRealtime()
                if (fullscreen) exitFullscreen()
                root.post { showQuickBar() }
            }
            return true
        }
        if (e.action == KeyEvent.ACTION_DOWN && (e.keyCode == KeyEvent.KEYCODE_DPAD_UP || e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) &&
            !fullscreen && dialogs == 0 && !isBlackout()
        ) {
            if (navTopZone(e.keyCode == KeyEvent.KEYCODE_DPAD_UP)) {
                lastControlAt = SystemClock.elapsedRealtime()
                return true
            }
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.keyCode == KeyEvent.KEYCODE_DPAD_UP && !fullscreen && dialogs == 0) {
            val f = currentFocus
            if (f != null && (f.tag is CardTag || f === moreView)) {
                val nx = f.focusSearch(View.FOCUS_UP)
                if (nx != null && nx in barFocus) {
                    lastControlAt = SystemClock.elapsedRealtime()
                    (if (catBtnView.isShown) catBtnView else modeBtnView).requestFocus()
                    return true
                }
            }
        }
        if (e.action == KeyEvent.ACTION_DOWN) {
            lastControlAt = SystemClock.elapsedRealtime()
            if (countdownTv.visibility != View.GONE) countdownTv.visibility = View.GONE
            if (fullscreen) {
                val backToList = ytFsMix && ytMode && e.keyCode == KeyEvent.KEYCODE_BACK
                ytFsMix = false
                exitFullscreen()
                if (backToList) { ytLeaveWatch(false); return true }
                if (!isMediaKey(e.keyCode)) return true
            } else if (isDpadKey(e.keyCode) && dialogs == 0) {
                val cf = currentFocus
                if (ytMode && suggestVisible && cf != null && isInSuggest(cf)) {
                    // Bang goi y nam de tren cac the ket qua: chi tim trong bang goi y (neu khong con tro nhay xuong the nam duoi bang)
                    val tg = suggestMove(cf, e.keyCode)
                    if (tg != null) { tg.requestFocus(); return true }
                    if (e.keyCode == KeyEvent.KEYCODE_DPAD_UP) { editBox.requestFocus(); return true }
                    return true   // het bang: dung yen, khong thoat ra ngoai
                }
                if (spatialMove(window?.decorView, cf, e.keyCode)) return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    /**
     * Muc ke tiep trong bang goi y theo huong mui ten: tim trong TAT CA cac muc cua bang (ke ca muc dang bi cuon ra ngoai khung),
     * chon muc gan nhat theo huong, cung hang/cot thi uu tien lech it nhat. Tra null neu khong con muc nao theo huong do.
     */
    private fun suggestMove(f: View, key: Int): View? {
        val l = ArrayList<View>()
        suggestBox.addFocusables(l, View.FOCUS_DOWN)
        val fr = screenRect(f)
        var best: View? = null
        var bestScore = Long.MAX_VALUE
        for (v in l) {
            if (v === f || !v.isShown || !v.isEnabled || v.width <= 0 || v.height <= 0) continue
            val r = screenRect(v)
            val dx = Math.abs(r.centerX() - fr.centerX()).toLong()
            val dy = Math.abs(r.centerY() - fr.centerY()).toLong()
            val score: Long = when (key) {
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (r.top < fr.bottom - 2) continue; (r.top - fr.bottom) * 4 + dx }
                KeyEvent.KEYCODE_DPAD_UP -> { if (r.bottom > fr.top + 2) continue; (fr.top - r.bottom) * 4 + dx }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (r.left < fr.right - 2 || dy > maxOf(fr.height(), r.height())) continue; (r.left - fr.right) + dy * 4 }
                else -> { if (r.right > fr.left + 2 || dy > maxOf(fr.height(), r.height())) continue; (fr.left - r.right) + dy * 4 }
            }
            if (score < bestScore) { bestScore = score; best = v }
        }
        return best
    }

    private fun isInSuggest(v: View): Boolean {
        var p: android.view.ViewParent? = v.parent
        while (p != null) { if (p === suggestBox) return true; p = p.parent }
        return false
    }

    private fun isDpadKey(k: Int) = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
        k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT

    private fun screenRect(v: View): android.graphics.Rect {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return android.graphics.Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }

    /**
     * Di chuyen con tro "di thang": Trai/Phai chi nhay toi nut CUNG HANG, Len/Xuong toi nut CUNG COT, ke ca khi o giua
     * la khoang trong (Android mac dinh co luc nhay cheo sang nut lech hang). Chon nut cung hang/cot GAN NHAT; khong co nut
     * nao thang hang thi tra false de Android tu chon nhu cu. Tra true neu da chuyen con tro.
     */
    private fun spatialMove(rootV: View?, f: View?, keyCode: Int): Boolean {
        if (rootV == null || f == null) return false
        val horiz = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (f is EditText || (horiz && f is SliderView) || f.parent is android.widget.AdapterView<*>) return false
        val fr = screenRect(f)
        val list = ArrayList<View>()
        rootV.addFocusables(list, View.FOCUS_DOWN)
        var best: View? = null
        var bestGap = Int.MAX_VALUE
        var bestOv = -1
        for (v in list) {
            if (v === f || !v.isShown || !v.isEnabled || v.width <= 0 || v.height <= 0) continue
            val r = screenRect(v)
            val gap: Int
            val ov: Int
            val minExt: Int
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (r.left < fr.right - 2) continue; gap = r.left - fr.right }
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (r.right > fr.left + 2) continue; gap = fr.left - r.right }
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (r.top < fr.bottom - 2) continue; gap = r.top - fr.bottom }
                else -> { if (r.bottom > fr.top + 2) continue; gap = fr.top - r.bottom }
            }
            if (horiz) {
                ov = minOf(fr.bottom, r.bottom) - maxOf(fr.top, r.top)
                minExt = minOf(fr.height(), r.height())
            } else {
                ov = minOf(fr.right, r.right) - maxOf(fr.left, r.left)
                minExt = minOf(fr.width(), r.width())
            }
            if (ov < minExt * 0.4f) continue // khong thang hang / thang cot
            if (gap < bestGap || (gap == bestGap && ov > bestOv)) { best = v; bestGap = gap; bestOv = ov }
        }
        val target = best ?: return false
        val dirConst = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            else -> View.FOCUS_DOWN
        }
        if (target === f.focusSearch(dirConst)) return false // Android da chon dung nut do roi
        return target.requestFocus()
    }

    // ================================================================== CHE DO: MUSIC, KARAOKE | YOUTUBE

    private var ytMode = false
    private var oldMode = false
    private val pins = ArrayList<PinChannel>()
    private val pinNew = HashSet<String>()      // ten kenh ghim (chu thuong) dang co video moi
    private var pinCheckAt = 0L
    private lateinit var oldBtnView: LinearLayout
    private lateinit var oldBtnLbl: TextView
    private lateinit var ytNavScroll: android.widget.HorizontalScrollView
    private lateinit var ytNavRow: LinearLayout
    private var resumeSavedAt = 0L
    private val ytResumeAt = HashMap<String, Long>()   // video xem do dang hien o Trang chu (Old): id -> vi tri ms

    private fun ytOld(): Boolean = ytMode && oldMode
    private fun ytColsNow(): Int {
        val base = core?.settings?.ytGridCols ?: 4
        return if (ytOld()) minOf(base, 3) else base
    }
    private fun loadPins() {
        val sp = core?.settings?.sp ?: return
        pins.clear()
        pins.addAll(PinChannels.load(sp))
    }
    private fun pinOf(channel: String): PinChannel? = pins.firstOrNull { it.name.equals(channel, true) }

    private fun skinOld() {
        if (!::oldBtnView.isInitialized) return
        val bg = if (oldMode) 0xFFE53935.toInt() else 0xFF6A6A80.toInt()
        focusable(oldBtnView, box(bg, 34), box(bg, 34, 3, CYAN))
        oldBtnLbl.text = if (oldMode) "Old ✓" else "Old"
    }

    /** Bat/tat che do Old: doi chip, co chu, so o moi hang; vao Yeu thich khi bat. */
    private fun setOld(on: Boolean) {
        if (oldMode == on) return
        oldMode = on
        try { Settings(this).ytOld = on } catch (e: Throwable) { }
        skinOld()
        if (::ytNavRow.isInitialized) ytBuildNav()
        root.post { rebuildQuickBar() }
        toast(if (on) "Old BẬT: chữ to, ít nút, kênh ghim" else "Old TẮT: giao diện đầy đủ")
        if (ytMode && core != null) ytOpenTab(if (on) "favs" else "home")
        oldBtnView.post { oldBtnView.requestFocus() }
        if (on && ytMode && core != null) { OldAuto.done = true; ytStartRandom() }
    }
    private lateinit var idleBg: ImageView
    private var ytWatching = false
    private var ytTab = "home"
    private var ytHomeKey = "home"   // chip dang sang khi o trang chu: home|foryou|hot|music|game|tech|live|anime|news
    private val ytHomeKeys = arrayOf("foryou", "hot", "music", "game", "tech", "live", "anime", "news")
    private var ytCols = 4
    private var ytGen = 0
    private var ytJob: Job? = null
    private var ytLoading = false
    private var ytHasMore = false
    private var ytPage = 0
    private var ytQuery = ""
    private var ytRow: LinearLayout? = null
    private var ytRowN = 0
    private val ytShown = HashSet<String>()
    private val ytCards = ArrayList<View>()
    private var ytMoreFn: (() -> Unit)? = null
    private var ytRelFor = ""
    private var ytLastCur = ""
    private var ytPlayAt = 0L
    private var ytReturnFocus: View? = null
    private val ytNavBtns = LinkedHashMap<String, LinearLayout>()
    private lateinit var ytSuggestHolder: FrameLayout   // diem neo (cao 0) trong khung YOUTUBE
    private lateinit var ytSuggestOverlay: FrameLayout   // khung chua bang goi y, nam tren video
    private lateinit var ytChipScroll: android.widget.HorizontalScrollView
    private lateinit var ytChipRow: LinearLayout
    private lateinit var ytListView: LinearLayout
    private lateinit var ytGrid: LinearLayout
    private lateinit var ytStatus: TextView
    private lateinit var ytWatchView: LinearLayout
    private lateinit var ytSlot: View
    private lateinit var ytWTitle: TextView
    private lateinit var ytWChan: TextView
    private lateinit var ytPlayIcon: IconView
    private lateinit var ytPlayBtn: FrameLayout
    private lateinit var ytFavIcon: IconView
    private lateinit var ytFavBtn: FrameLayout
    private lateinit var ytRelBox: LinearLayout

    private fun activeSlot(): View = if (ytMode && ytWatching && ::ytSlot.isInitialized) ytSlot else slot

    /** Bam nut Che do: xo xuong ngay duoi nut, 2 lua chon. */
    private fun showModeMenu() {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(sectionLabel("CHẾ ĐỘ"), lin(-1, -2, l = 8, b = 4))
        var dlg: AlertDialog? = null
        var focusRow: View? = null
        fun opt(emoji: String, label: String, sub: String, yt: Boolean) {
            val on = ytMode == yt
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(18), 0, p(18), 0)
            focusable(r, if (on) box(0x33FF1744, 22, 2, RED) else box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
            r.addView(lbl(emoji, 30, Color.WHITE, true), lin(-2, -2))
            val tc = LinearLayout(this)
            tc.orientation = LinearLayout.VERTICAL
            tc.addView(lbl(label, 22, TXT, true, 1), lin(-1, -2))
            tc.addView(lbl(sub, 16, MUTED, false, 1), lin(-1, -2, t = 2))
            r.addView(tc, lin(0, -2, 1f, l = 14))
            if (on) r.addView(IconView(this, "check", RED), lin(p(28), p(28)))
            r.setOnClickListener { dlg?.dismiss(); setUiMode(yt) }
            body.addView(r, lin(-1, p(76), t = 10))
            if (on) focusRow = r
        }
        opt("🎤", "MUSIC, KARAOKE", "Nghe nhạc, hát karaoke, hàng đợi", false)
        // Che do 3: ban sao nguyen si cua S-Karaoke (package vn.savify.skaraoke), mo thanh man hinh rieng; BACK/Thoat de quay ve day
        run {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(18), 0, p(18), 0)
            focusable(r, box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
            r.addView(lbl("🎶", 30, Color.WHITE, true), lin(-2, -2))
            val tc = LinearLayout(this)
            tc.orientation = LinearLayout.VERTICAL
            tc.addView(lbl("KARAOKE", 22, TXT, true, 1), lin(-1, -2))
            tc.addView(lbl("S-Karaoke gốc, điều khiển bằng điện thoại", 16, MUTED, false, 1), lin(-1, -2, t = 2))
            r.addView(tc, lin(0, -2, 1f, l = 14))
            r.setOnClickListener {
                dlg?.dismiss()
                // Sang KARAOKE: nhac cua 2 che do kia (MUSIC,KARAOKE va YOUTUBE) ngung han, KARAOKE tu phat bai cua no
                try { core?.controller?.pause() } catch (e: Throwable) { }
                try {
                    startActivity(Intent(this, vn.savify.skaraoke.MainActivity::class.java))
                } catch (e: Throwable) {
                    toast("Không mở được chế độ KARAOKE")
                }
            }
            body.addView(r, lin(-1, p(76), t = 10))
        }
        opt("▶", "STUBE", "Xem video kiểu YouTube", true)
        // Che do 4: STIVI - xem truyen hinh truc tuyen, mo thanh man hinh rieng (StiviActivity); Back 2 lan hoac menu Che do trong STivi de quay ve day
        run {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(p(18), 0, p(18), 0)
            focusable(r, box(PANEL2, 22, 2, BORDER), box(FOCUS, 22, 3, CYAN))
            r.addView(lbl("📺", 30, Color.WHITE, true), lin(-2, -2))
            val tc = LinearLayout(this)
            tc.orientation = LinearLayout.VERTICAL
            tc.addView(lbl("STIVI", 22, TXT, true, 1), lin(-1, -2))
            tc.addView(lbl("Xem truyền hình trực tuyến", 16, MUTED, false, 1), lin(-1, -2, t = 2))
            r.addView(tc, lin(0, -2, 1f, l = 14))
            r.setOnClickListener {
                dlg?.dismiss()
                try { core?.controller?.pause() } catch (e: Throwable) { }
                try {
                    startActivity(Intent(this, StiviActivity::class.java))
                } catch (e: Throwable) {
                    toast("Không mở được chế độ STIVI")
                }
            }
            body.addView(r, lin(-1, p(76), t = 10))
        }
        val d = showSheet(body, 520)
        dlg = d
        try {
            val loc = IntArray(2)
            modeBtnView.getLocationOnScreen(loc)
            val w = d.window
            if (w != null) {
                val lp = w.attributes
                lp.gravity = Gravity.TOP or Gravity.START
                lp.x = (loc[0] + modeBtnView.width - p(520)).coerceAtLeast(0)
                lp.y = loc[1] + modeBtnView.height + p(8)
                lp.dimAmount = 0.35f
                w.attributes = lp
            }
        } catch (e: Exception) {
        }
        focusRow?.requestFocus()
    }

    private class MusicResume(val id: String, val title: String, val channel: String, val dur: Int, val pos: Long, val paused: Boolean)
    private var musicResume: MusicResume? = null

    /** Roi MUSIC sang YOUTUBE: nho bai dang hat (vi tri, dang phat / tam dung) de quay lai thi hat tiep dung bai do. */
    private fun rememberMusic() {
        musicResume = null
        val c = core ?: return
        val cur = c.controller.currentItem() ?: return
        val st = c.controller.ui.value.state
        if (st != PState.PLAYING && st != PState.PAUSED) return
        val pos = try { c.controller.player.currentPosition } catch (e: Throwable) { 0L }
        musicResume = MusicResume(cur.videoId, cur.title, cur.channel, cur.durationSec, pos, st == PState.PAUSED)
    }

    /** Tu YOUTUBE ve MUSIC: neu giua chung co phat video YouTube lam doi bai thi phat lai bai cu tu vi tri cu; con khong thi cu hat tiep. */
    private fun restoreMusic() {
        val m = musicResume ?: return
        musicResume = null
        val c = core ?: return
        if (c.controller.currentItem()?.videoId == m.id) return
        playNowItem(m.id, m.title, m.channel, m.dur)
        if (m.pos > 3000L || m.paused) {
            scope.launch {
                repeat(24) {
                    delay(500)
                    if (c.controller.currentItem()?.videoId == m.id && c.controller.ui.value.state == PState.PLAYING) {
                        if (m.pos > 3000L) c.controller.seekTo(m.pos, 0L)
                        if (m.paused) c.controller.pause()
                        return@launch
                    }
                }
            }
        }
    }

    private fun setUiMode(yt: Boolean) {
        if (ytMode == yt) return
        Settings(this).uiMode = if (yt) "yt" else "music"
        if (yt) rememberMusic()
        applyUiMode(yt, false)
        if (!yt) restoreMusic()
        toast(if (yt) "Chế độ STUBE" else "Chế độ MUSIC, KARAOKE")
        modeBtnView.post { modeBtnView.requestFocus() }
    }

    /** Doi giao dien giua 2 che do (thanh tren cung dung chung; phan than + vong CH+/CH- doi theo che do). */
    private fun applyUiMode(yt: Boolean, initial: Boolean) {
        ytMode = yt
        hideSuggest()
        if (!yt) ytLeaveWatch(false)
        centerView.visibility = if (yt) View.GONE else View.VISIBLE
        rightView.visibility = if (yt) View.GONE else View.VISIBLE
        queuePanel.visibility = if (yt || queueHidden) View.GONE else View.VISIBLE
        ytBodyView.visibility = if (yt) View.VISIBLE else View.GONE
        catBtnView.visibility = if (yt) View.GONE else View.VISIBLE
        if (::oldBtnView.isInitialized) oldBtnView.visibility = if (yt) View.VISIBLE else View.GONE
        // bang goi y tim kiem dung chung: chuyen sang khung cua che do dang dung
        (suggestScroll.parent as? ViewGroup)?.removeView(suggestScroll)
        if (yt) {
            ytSuggestOverlay.removeAllViews()
            suggestScroll.background = box(BG, 18, 2, BORDER)   // nen dac: khong de video lo qua khe giua cac dong
            suggestScroll.setPadding(p(6), p(6), p(6), p(6))
            ytSuggestOverlay.addView(suggestScroll, FrameLayout.LayoutParams(-1, -2))
            ytSuggestOverlay.post { ytPositionSuggest() }
        } else {
            ytSuggestOverlay.removeAllViews()
            suggestScroll.background = null
            suggestScroll.setPadding(0, 0, 0, 0)
            centerCol.addView(suggestScroll, 0, lin(-1, -2, t = 8))
        }
        videoBox.visibility = if (yt && !ytWatching) View.GONE else View.VISIBLE
        if (!initial) rebuildQuickBar()
        if (yt) {
            if (core != null) {
                if (ytOld() && !initial) ytTab = "favs"
                ytOpenTab(ytTab)
            }
        } else {
            dash.post { applyVideoBox(); fitSurface() }
        }
        refreshFsBtn()   // so giay tu phong lon rieng cho tung che do
    }

    private fun rebuildQuickBar() {
        hideQuickBar(false)
        if (::quickBar.isInitialized) root.removeView(quickBar)
        quickBarBtns.clear()
        radialPos.clear()
        karaokeBtns.removeAll { it.second == 40 }
        buildQuickBar()
    }

    // ---- Nut karaoke (hang nut duoi khung DANG PHAT, vong CH+/CH-, menu Danh Muc): dung chung 1 trang thai

    private fun skinKaraoke(f: FrameLayout, on: Boolean, radius: Int) {
        val bg = if (on) 0xFFE53935.toInt() else 0xFF6A6A80.toInt()
        focusable(f, box(bg, radius), box(bg, radius, 4, CYAN))
        f.contentDescription = if (on) "Karaoke bật" else "Karaoke tắt"
    }

    private fun renderKaraokeBtn(on: Boolean) {
        karaokeOn = on
        for (k in karaokeBtns) skinKaraoke(k.first, on, k.second)
        // Dang hien bang goi y cua o tim kiem trong: doi sang bang chip karaoke / bang chip mac dinh theo nut Karaoke
        try {
            if (suggestVisible && !suggestBox.hasFocus() && searchEt.text.toString().isBlank() && dialogs == 0) renderSuggest("", null, emptyList())
        } catch (e: Throwable) { }
    }

    private fun dockKaraoke(): FrameLayout {
        val f = FrameLayout(this)
        f.addView(IconView(this, "karaoke", Color.WHITE), FrameLayout.LayoutParams(p(40), p(40), Gravity.CENTER))
        f.setOnClickListener { toggleKaraokeFromTv() }
        karaokeBtns.add(Pair(f, DOCK / 2))
        skinKaraoke(f, karaokeOn, DOCK / 2)
        return f
    }

    // ---- Khung noi dung cua che do YOUTUBE (bo cuc kieu Stream Tube: hang dieu huong, the video lon, trang xem + video lien quan)

    private fun buildYtBody(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        ytNavScroll = android.widget.HorizontalScrollView(this)
        ytNavScroll.isHorizontalScrollBarEnabled = false
        ytNavScroll.isFillViewport = true
        ytNavRow = LinearLayout(this)
        ytNavRow.orientation = LinearLayout.HORIZONTAL
        ytNavRow.gravity = Gravity.CENTER_VERTICAL
        ytNavScroll.addView(ytNavRow, FrameLayout.LayoutParams(-1, -1))
        col.addView(ytNavScroll, lin(-1, p(56)))
        ytBuildNav()

        ytSuggestHolder = FrameLayout(this)
        col.addView(ytSuggestHolder, lin(-1, 0, t = 6))   // chi la diem neo: bang goi y ve de len tren, khong chiem cho
        ytSuggestHolder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> ytPositionSuggest() }

        ytListView = LinearLayout(this)
        ytListView.orientation = LinearLayout.VERTICAL
        ytChipScroll = android.widget.HorizontalScrollView(this)
        ytChipScroll.isHorizontalScrollBarEnabled = false
        ytChipRow = LinearLayout(this)
        ytChipRow.orientation = LinearLayout.HORIZONTAL
        ytChipRow.gravity = Gravity.CENTER_VERTICAL
        ytChipScroll.addView(ytChipRow, FrameLayout.LayoutParams(-2, -1))
        ytListView.addView(ytChipScroll, lin(-1, p(56), t = 8, b = 6))
        ytStatus = lbl("", 18, MUTED, false, 1)
        ytListView.addView(ytStatus, lin(-1, p(28), l = 8))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.clipToPadding = false
        ytGrid = LinearLayout(this)
        ytGrid.orientation = LinearLayout.VERTICAL
        ytGrid.setPadding(p(4), p(6), p(4), p(20))
        sv.addView(ytGrid, FrameLayout.LayoutParams(-1, -2))
        ytListView.addView(sv, lin(-1, 0, 1f))

        ytWatchView = buildYtWatch()
        val content = FrameLayout(this)
        content.addView(ytListView, FrameLayout.LayoutParams(-1, -1))
        content.addView(ytWatchView, FrameLayout.LayoutParams(-1, -1))
        col.addView(content, lin(-1, 0, 1f))
        return col
    }


    /** Dung lai hang chip tren cung. Binh thuong: 1 hang co dinh. Old: it chip, chu to, kenh ghim chen giua Yeu thich va Dang ky (cuon ngang). */
    private fun ytBuildNav() {
        ytNavRow.removeAllViews()
        ytNavBtns.clear()
        val old = ytOld()
        val items = ArrayList<Triple<String, String, () -> Unit>>()
        fun add(k: String, l: String, a: () -> Unit) { items.add(Triple(k, l, a)) }
        add("home", "Trang chủ") { ytOpenTab("home") }
        if (!old) add("hot", "Thịnh hành") { ytHomeChip(1) }
        add("foryou", "Dành cho bạn") { ytHomeChip(0) }
        add("favs", "Yêu thích") { ytOpenTab("favs") }
        if (old) for (g in pinGroups()) {
            val f = g[0].folder
            if (f.isEmpty()) add("pin:" + g[0].name.lowercase(), g[0].name) { ytOpenPin(g[0]) }
            else add("folder:" + f.lowercase(), "📁 " + f + " (" + g.size + ")") { showFolderDialog(f) }
        }
        if (!old) {
            add("music", "Âm nhạc") { ytHomeChip(2) }
            add("anime", "Hoạt hình") { ytHomeChip(6) }
            add("game", "Trò chơi") { ytHomeChip(3) }
            add("news", "Tin tức") { ytHomeChip(7) }
            add("tech", "Công nghệ") { ytHomeChip(4) }
            add("live", "Trực tiếp") { ytHomeChip(5) }
        }
        add("subs", "Đăng ký") { ytOpenTab("subs") }
        add("lib", "Thư viện") { ytOpenTab("lib") }
        add("settings", "Cài đặt") { showSettings() }
        (ytNavScroll.layoutParams as? ViewGroup.LayoutParams)?.let { it.height = if (old) p(72) else p(56); ytNavScroll.layoutParams = it }
        val navAvail = resources.displayMetrics.widthPixels - p(64)
        val meter = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        meter.typeface = Typeface.DEFAULT_BOLD
        fun navW(text: String, size: Int): Float {
            meter.textSize = size * sc
            return meter.measureText(text) + 2 * (size * 0.55f * sc)
        }
        var navSize = if (old) 27 else 22
        if (!old) while (navSize > 11 && items.sumOf { navW(it.second, navSize).toDouble() } + p(6 * items.size) > navAvail) navSize--
        for ((key, label, act) in items) {
            val b = LinearLayout(this)
            b.orientation = LinearLayout.HORIZONTAL
            b.gravity = Gravity.CENTER
            val pin = if (old && key.startsWith("pin:")) pins.firstOrNull { "pin:" + it.name.lowercase() == key } else null
            if (pin != null) {
                val iv = ImageView(this)
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                iv.setBackgroundColor(THUMB)
                iv.clipToOutline = true
                iv.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
                }
                b.addView(iv, lin(p(48), p(48), l = 10))
                if (pin.avatar.isNotEmpty()) Img.load(iv, pin.avatar) else loadPinAvatar(pin, iv)
            }
            b.addView(lbl(label, navSize, TXT, true, 1), lin(-2, -2))
            if (pin != null && pinNew.contains(pin.name.lowercase())) {
                val nb = lbl("MỚI", 17, Color.WHITE, true)
                nb.background = box(0xFFE53935.toInt(), 10)
                nb.setPadding(p(8), p(2), p(8), p(2))
                b.addView(nb, lin(-2, -2, l = 8))
            }
            b.contentDescription = label
            b.setOnClickListener { act() }
            if (pin != null) b.setOnLongClickListener { showPinMenu(pin); true }
            if (old && key.startsWith("folder:")) {
                val fname = pins.firstOrNull { it.folder.isNotEmpty() && "folder:" + it.folder.lowercase() == key }?.folder ?: ""
                if (fname.isNotEmpty()) {
                    b.setOnLongClickListener { showFolderMenu(fname); true }
                    if (pins.any { it.folder.equals(fname, true) && pinNew.contains(it.name.lowercase()) }) {
                        val nb = lbl("MỚI", 17, Color.WHITE, true)
                        nb.background = box(0xFFE53935.toInt(), 10)
                        nb.setPadding(p(8), p(2), p(8), p(2))
                        b.addView(nb, lin(-2, -2, l = 8))
                    }
                }
            }
            ytNavBtns[key] = b
            if (old) {
                b.setPadding(p(if (pin != null) 8 else 22), 0, p(22), 0)
                ytNavRow.addView(b, lin(-2, p(64), r = 10))
            } else {
                ytNavRow.addView(b, lin(0, p(52), navW(label, navSize), r = 6))
            }
        }
        ytRenderNav()
        if (old) ytRefreshPinNew()
    }

    // ---- Kenh ghim (STUBE)

    private fun loadPinAvatar(pin: PinChannel, iv: ImageView) {
        val sp = core?.settings?.sp ?: return
        scope.launch {
            val url = try { withContext(Dispatchers.IO) { SearchService.channelAvatar(pin.videoId) } } catch (e: CancellationException) { throw e } catch (e: Throwable) { "" }
            if (url.isEmpty()) return@launch
            val i = pins.indexOfFirst { it.name.equals(pin.name, true) }
            if (i >= 0) {
                pins[i] = pins[i].copy(avatar = url)
                PinChannels.save(sp, pins)
            }
            Img.load(iv, url)
        }
    }

    /** Kiem tra (nen, toi da moi 20 phut) kenh ghim nao co video moi hon lan xem truoc de dan nhan MOI. */
    private fun ytRefreshPinNew() {
        val sp = core?.settings?.sp ?: return
        val now = SystemClock.elapsedRealtime()
        if (pins.isEmpty() || (pinCheckAt != 0L && now - pinCheckAt < 20 * 60_000L)) return
        pinCheckAt = now
        val snap = ArrayList(pins)
        scope.launch {
            var changed = false
            for (pn in snap.take(10)) {
                val latest: String = (try {
                    withContext(Dispatchers.IO) { SearchService.search("ch:" + pn.videoId, 0, false).first.firstOrNull { it.kind == "video" }?.videoId }
                } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }) ?: continue
                val seen = PinChannels.seen(sp).optString(pn.name.lowercase(), "")
                if (seen.isEmpty()) { PinChannels.setSeen(sp, pn.name, latest); continue }
                if (seen != latest && pinNew.add(pn.name.lowercase())) changed = true
            }
            if (changed && ytOld() && ::ytNavRow.isInitialized) ytBuildNav()
        }
    }

    private fun ytOpenPin(pin: PinChannel) {
        if (core == null) return
        ytTab = "pin:" + pin.name.lowercase()
        pinNew.remove(pin.name.lowercase())
        ytLeaveWatch(false)
        hideSuggest()
        val gen = ytStart()
        ytSetChips(emptyList(), 0)
        ytRenderNav()
        ytSearchGen(gen, "ch:" + pin.videoId)
        scope.launch {
            // ghi nho video moi nhat da thay de bo nhan MOI
            val latest = try { withContext(Dispatchers.IO) { SearchService.search("ch:" + pin.videoId, 0, false).first.firstOrNull { it.kind == "video" }?.videoId } } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }
            val sp = core?.settings?.sp
            if (latest != null && sp != null) PinChannels.setSeen(sp, pin.name, latest)
            if (ytOld() && ::ytNavRow.isInitialized && ytTab.startsWith("pin:")) { val keep = ytNavBtns[ytTab]?.hasFocus() == true; ytBuildNav(); if (keep) ytNavBtns[ytTab]?.requestFocus() }
        }
        val nb = ytNavBtns[ytTab] ?: ytNavBtns[chipKeyOf(pin)]
        val cf = currentFocus
        if (nb != null && (cf == null || ytCards.contains(cf) || cf === nb)) nb.post { nb.requestFocus() }
    }

    private fun addPin(h: SearchHit) {
        val sp = core?.settings?.sp ?: return
        if (h.channel.isBlank() || h.videoId.startsWith("local:")) { toast("Không ghim được kênh này"); return }
        if (pinOf(h.channel) != null) { toast("Kênh này đã được ghim"); return }
        if (pins.size >= 30) { toast("Đã ghim tối đa 30 kênh"); return }
        pins.add(PinChannel(h.channel, h.videoId))
        PinChannels.save(sp, pins)
        toast("Đã ghim kênh “${h.channel.take(30)}”" + if (oldMode) "" else " (hiện ở chế độ Old)")
        if (::ytNavRow.isInitialized) ytBuildNav()
    }

    private fun removePin(pin: PinChannel) {
        val sp = core?.settings?.sp ?: return
        pins.removeAll { it.name.equals(pin.name, true) }
        PinChannels.save(sp, pins)
        toast("Đã bỏ ghim kênh “${pin.name.take(30)}”")
        val was = ytTab == "pin:" + pin.name.lowercase()
        if (::ytNavRow.isInitialized) ytBuildNav()
        if (was) ytOpenTab("favs")
    }

    /** Nhom hien thi tren hang chip: moi kenh le la 1 nhom; cac kenh cung thu muc gop thanh 1 nhom (o vi tri kenh dau tien cua thu muc). */
    private fun pinGroups(): MutableList<MutableList<PinChannel>> {
        val out = ArrayList<MutableList<PinChannel>>()
        val fIdx = HashMap<String, Int>()
        for (pn in pins) {
            if (pn.folder.isEmpty()) { out.add(mutableListOf(pn)); continue }
            val k = pn.folder.lowercase()
            val i = fIdx[k]
            if (i == null) { fIdx[k] = out.size; out.add(mutableListOf(pn)) } else out[i].add(pn)
        }
        return out
    }

    private fun commitPins(groups: List<List<PinChannel>>, focusKey: String? = null) {
        val sp = core?.settings?.sp ?: return
        pins.clear()
        for (g in groups) pins.addAll(g)
        PinChannels.save(sp, pins)
        if (::ytNavRow.isInitialized) {
            ytBuildNav()
            if (focusKey != null) ytNavBtns[focusKey]?.let { v -> v.post { v.requestFocus() } }
        }
    }

    private fun chipKeyOf(pn: PinChannel): String = if (pn.folder.isEmpty()) "pin:" + pn.name.lowercase() else "folder:" + pn.folder.lowercase()

    /** Doi cho kenh: ngoai thu muc -> doi cho tren hang chip; trong thu muc -> doi cho trong thu muc. */
    private fun movePin(pin: PinChannel, dir: Int) {
        val groups = pinGroups()
        val gi = groups.indexOfFirst { g -> g.any { it.name.equals(pin.name, true) } }
        if (gi < 0) return
        if (pin.folder.isEmpty()) {
            val t = gi + dir
            if (t !in groups.indices) { toast(if (dir < 0) "Đã ở đầu hàng" else "Đã ở cuối hàng"); return }
            java.util.Collections.swap(groups, gi, t)
            commitPins(groups, chipKeyOf(pin))
        } else {
            val g = groups[gi]
            val i = g.indexOfFirst { it.name.equals(pin.name, true) }
            val t = i + dir
            if (t !in g.indices) { toast("Đã ở " + (if (dir < 0) "đầu" else "cuối") + " thư mục"); return }
            java.util.Collections.swap(g, i, t)
            commitPins(groups)
            toast("Đã dời")
        }
    }

    private fun moveFolder(folder: String, dir: Int) {
        val groups = pinGroups()
        val gi = groups.indexOfFirst { it[0].folder.equals(folder, true) }
        val t = gi + dir
        if (gi < 0 || t !in groups.indices) { toast(if (dir < 0) "Đã ở đầu hàng" else "Đã ở cuối hàng"); return }
        java.util.Collections.swap(groups, gi, t)
        commitPins(groups, "folder:" + folder.lowercase())
    }

    private fun setPinFolder(pin: PinChannel, folder: String) {
        val i = pins.indexOfFirst { it.name.equals(pin.name, true) }
        if (i < 0) return
        pins[i] = pins[i].copy(folder = folder)
        commitPins(pinGroups(), if (folder.isEmpty()) "pin:" + pin.name.lowercase() else "folder:" + folder.lowercase())
        toast(if (folder.isEmpty()) "Đã đưa kênh ra khỏi thư mục" else "Đã cho vào thư mục “$folder”")
    }

    private fun showPinFolderChooser(pin: PinChannel) {
        val presets = listOf("Gia đình", "Âm nhạc", "Tin tức", "Giải trí", "Phim", "Học tập", "Thể thao", "Khác")
        val existing = pins.map { it.folder }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val names = existing + presets.filter { p -> existing.none { it.equals(p, true) } }
        var dlg: AlertDialog? = null
        dlg = scrollPickDialog("Cho “${pin.name.take(26)}” vào thư mục", listOf("＋  Thư mục mới (tự đặt tên)…") + names.map { "📁  " + it }) { i, _ ->
            dlg?.dismiss()
            if (i == 0) askText("Tên thư mục mới", "") { nn -> setPinFolder(pin, nn) } else setPinFolder(pin, names[i - 1])
        }
    }

    private fun showFolderDialog(folder: String) {
        val members = pins.filter { it.folder.equals(folder, true) }
        if (members.isEmpty()) return
        var dlg: AlertDialog? = null
        val btns = ArrayList<TextView>()
        dlg = scrollPickDialog("📁 $folder  ·  giữ OK vào kênh: dời / bỏ ghim", members.map { "📺  " + it.name + (if (pinNew.contains(it.name.lowercase())) "  ·  MỚI" else "") }, null, btns) { i, _ ->
            dlg?.dismiss()
            ytOpenPin(members[i])
        }
        btns.forEachIndexed { i, b -> b.setOnLongClickListener { dlg?.dismiss(); showPinMenu(members[i]); true } }
    }

    private fun askText(title: String, initial: String, onOk: (String) -> Unit) {
        var dlg: AlertDialog? = null
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.addView(lbl(title, 26, TXT, true, 2), lin(-1, -2, b = 12))
        val et = EditText(this)
        et.setTextColor(TXT)
        et.sz(24)
        et.setSingleLine(true)
        et.setText(initial)
        et.setSelection(et.text.length)
        et.background = box(PANEL2, 18, 2, BORDER)
        et.setPadding(p(18), p(10), p(18), p(10))
        et.setOnFocusChangeListener { _, f -> et.background = if (f) box(PANEL2, 18, maxOf(p(6), 4), RING) else box(PANEL2, 18, 2, BORDER) }
        body.addView(et, lin(-1, p(64)))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val ok = sheetBtn("Lưu", true) {
            val t = et.text.toString().trim().take(24)
            if (t.isEmpty()) toast("Tên không được để trống") else { dlg?.dismiss(); onOk(t) }
        }
        val cancel = sheetBtn("Hủy", false) { dlg?.dismiss() }
        row.addView(ok, lin(0, p(56), 1f, r = 10))
        row.addView(cancel, lin(0, p(56), 1f))
        body.addView(row, lin(-1, -2, t = 14))
        dlg = showSheet(body, 760)
        et.post { et.requestFocus() }
    }

    private fun renameFolder(folder: String) {
        askText("Đổi tên thư mục", folder) { nn ->
            for (k in pins.indices) if (pins[k].folder.equals(folder, true)) pins[k] = pins[k].copy(folder = nn)
            commitPins(pinGroups(), "folder:" + nn.lowercase())
            toast("Đã đổi tên thành “$nn”")
        }
    }

    private fun showFolderMenu(folder: String) {
        menuSheet("Thư mục: $folder", listOf(
            Pair("◀  Dời sang trái") { moveFolder(folder, -1) },
            Pair("▶  Dời sang phải") { moveFolder(folder, 1) },
            Pair("✏  Đổi tên thư mục") { renameFolder(folder) },
            Pair("📤  Giải tán thư mục (đưa kênh ra ngoài)") {
                for (k in pins.indices) if (pins[k].folder.equals(folder, true)) pins[k] = pins[k].copy(folder = "")
                commitPins(pinGroups())
                toast("Đã giải tán thư mục “$folder”")
            },
            Pair("↩  Đóng") {}
        ))
    }

    private fun showPinMenu(pin: PinChannel) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add(Pair("◀  Dời sang trái") { movePin(pin, -1) })
        items.add(Pair("▶  Dời sang phải") { movePin(pin, 1) })
        items.add(Pair(if (pin.folder.isEmpty()) "📁  Cho vào thư mục…" else "📁  Đổi thư mục…") { showPinFolderChooser(pin) })
        if (pin.folder.isNotEmpty()) items.add(Pair("📤  Đưa ra khỏi thư mục") { setPinFolder(pin, "") })
        items.add(Pair("📌  Bỏ ghim kênh này") { removePin(pin) })
        items.add(Pair("↩  Đóng") {})
        menuSheet("Kênh ghim: ${pin.name}", items)
    }

    /** Menu giu OK tren video o che do Old: it lua chon cho de dung. */
    private fun showOldCardMenu(h: SearchHit) {
        val pin = pinOf(h.channel)
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add(Pair("▶  Phát") { stopChannelLoop(); ytPlay(h) })
        if (h.channel.isNotBlank()) items.add(Pair("📺  Phát kênh này") { playChannelLoop(h) })
        items.add(Pair("🔀  Phát ngẫu nhiên") { ytStartRandom(h) })
        if (h.channel.isNotBlank()) items.add(if (pin == null) Pair("📌  Ghim kênh này") { addPin(h) } else Pair("📌  Bỏ ghim kênh này") { removePin(pin) })
        items.add(Pair("🎯  Giống video này") { ytRunSearch("rel:" + h.videoId) })
        items.add(Pair("↩  Đóng") {})
        menuSheet(h.title, items)
    }

    private fun buildYtWatch(): LinearLayout {
        val dm = resources.displayMetrics
        val relW = p(540)
        val leftW = dm.widthPixels - p(64) - relW - p(24)
        val slotH = minOf(leftW * 9 / 16, dm.heightPixels - p(150 + 60 + 10 + 250)).coerceAtLeast(p(200))
        val w = LinearLayout(this)
        w.orientation = LinearLayout.HORIZONTAL
        w.visibility = View.GONE
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        ytSlot = View(this)
        left.addView(ytSlot, lin(-1, slotH, t = 8))
        ytWTitle = lbl("", 30, TXT, true, 2)
        left.addView(ytWTitle, lin(-1, -2, t = 12))
        ytWChan = lbl("", 22, MUTED, false, 1)
        left.addView(ytWChan, lin(-1, -2, t = 2))
        val ctr = LinearLayout(this)
        ctr.orientation = LinearLayout.HORIZONTAL
        val b1 = tbtn("rew", false) { core?.controller?.seekTo(null, -10_000L) }
        val b2 = tbtn("pause", true) {
            val c = core ?: return@tbtn
            if (lastUi.state == PState.PAUSED) c.controller.resume() else c.controller.pause()
        }
        ytPlayBtn = b2.first
        ytPlayIcon = b2.second
        val b3 = tbtn("next", false) { core?.controller?.skip() }
        val b4 = tbtn("ff", false) { core?.controller?.seekTo(null, 10_000L) }
        val bf = tbtn("heart", false) { toggleNowFav() }
        ytFavBtn = bf.first
        ytFavIcon = bf.second
        val b5 = tbtn("fullscreen", false) {
            lastControlAt = SystemClock.elapsedRealtime()
            enterFullscreen()
        }
        val all = listOf(b1.first, b2.first, b3.first, b4.first, bf.first, b5.first)
        all.forEachIndexed { i, v -> ctr.addView(v, lin(0, p(70), 1f, r = if (i < all.size - 1) 8 else 0)) }
        left.addView(ctr, lin(-1, -2, t = 14))
        w.addView(left, lin(0, -1, 1f))

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.addView(lbl("VIDEO LIÊN QUAN", 22, MUTED, true), lin(-1, -2, l = 8, t = 8, b = 8))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        ytRelBox = LinearLayout(this)
        ytRelBox.orientation = LinearLayout.VERTICAL
        sv.addView(ytRelBox, FrameLayout.LayoutParams(-1, -2))
        right.addView(sv, lin(-1, 0, 1f))
        w.addView(right, lin(relW, -1, l = 24))
        return w
    }

    private fun ytRenderNav() {
        val sel = if (ytTab == "home") ytHomeKey else ytTab
        for ((k, b) in ytNavBtns) {
            val on = k == sel
            focusable(b, if (on) box(RED, 28) else box(PANEL2, 28, 2, BORDER), box(if (on) RED else FOCUS_CARD, 28, 4, CYAN))
            val c0 = if (on) Color.WHITE else TXT
            val first = b.getChildAt(0)
            if (first is IconView) first.set(first.kind, c0) else if (first is TextView) first.setTextColor(c0)
            (b.getChildAt(1) as? TextView)?.setTextColor(c0)
        }
    }

    private fun ytSetChips(items: List<Pair<String, () -> Unit>>, sel: Int) {
        ytChipRow.removeAllViews()
        if (items.isEmpty()) {
            ytChipScroll.visibility = View.GONE
            return
        }
        ytChipScroll.visibility = View.VISIBLE
        items.forEachIndexed { i, item ->
            val on = i == sel
            val t = lbl(item.first, if (ytOld()) 26 else 21, if (on) Color.WHITE else TXT, true, 1)
            t.gravity = Gravity.CENTER
            t.setPadding(p(22), 0, p(22), 0)
            focusable(t, if (on) box(RED, 24) else box(PANEL2, 24, 2, BORDER), box(if (on) RED else FOCUS_CARD, 24, 4, CYAN))
            t.setOnClickListener { item.second() }
            ytChipRow.addView(t, lin(-2, p(if (ytOld()) 60 else 48), r = 10))
        }
    }

    private fun ytClear() {
        ytGrid.removeAllViews()
        ytMoreView = null
        ytMoreHadFocus = false
        ytCards.clear()
        ytShown.clear()
        ytRow = null
        ytRowN = 0
        ytMoreFn = null
        ytHasMore = false
    }

    private fun ytStart(): Int {
        ytJob?.cancel()
        val gen = ++ytGen
        ytLoading = false
        ytCols = ytColsNow()
        ytResumeAt.clear()
        ytClear()
        return gen
    }

    private fun ytCardW(): Int {
        val gw = resources.displayMetrics.widthPixels - p(64) - p(8)
        return (gw - p(14) * (ytCols - 1)) / ytCols
    }

    private var ytTopPrefetchAt = 0L

    /** Vua tai xong danh sach: giai ma san 3 video dau (cach nhau) de bam la phat ngay. */
    private fun ytPrefetchTop() {
        val c = core ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - ytTopPrefetchAt < 4000L) return
        ytTopPrefetchAt = now
        val ids = ytCards.mapNotNull { (it.tag as? CardTag)?.hit }.filter { it.kind == "video" }.take(3).map { it.videoId }
        ids.forEachIndexed { i, id -> root.postDelayed({ Resolver.prefetch(id, c.settings.maxHeight) }, 300L * i) }
    }

    private var ytMoreView: View? = null
    private var ytMoreHadFocus = false
    private var ytMoreFocusIdx = 0

    /** Nut "Tai them" o cuoi luoi (STUBE, ca Old): hien khi con ket qua; bam OK/cham de tai tiep, loi mang thi bam lai de thu lai. */
    private fun ytUpdateMore() {
        val old = ytMoreView
        if (old != null && old.hasFocus()) { ytMoreHadFocus = true; ytMoreFocusIdx = ytCards.size }
        (old?.parent as? ViewGroup)?.removeView(old)
        ytMoreView = null
        if (!ytHasMore || ytCards.isEmpty()) return
        val f = FrameLayout(this)
        val tv = lbl(if (ytLoading) "Đang tải thêm…" else "▼  Tải thêm video", if (ytOld()) 27 else 22, TXT, true, 1)
        tv.gravity = Gravity.CENTER
        f.addView(tv, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        f.setPadding(p(8), p(16), p(8), p(16))
        focusable(f, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        f.setOnClickListener { ytMoreFn?.invoke() }
        f.setOnFocusChangeListener { _, hasF -> if (hasF) ytMoreFn?.invoke() }
        ytGrid.addView(f, lin(-1, -2, b = 14))
        ytMoreView = f
        if (ytMoreHadFocus) {
            ytMoreHadFocus = false
            ytCards.getOrNull(ytMoreFocusIdx)?.requestFocus()   // dang o nut "Tai them" -> nhay toi video moi dau tien
        }
    }

    private fun ytAppend(hits: List<SearchHit>) {
        ytMoreView?.let { m ->
            if (m.hasFocus()) { ytMoreHadFocus = true; ytMoreFocusIdx = ytCards.size }
            (m.parent as? ViewGroup)?.removeView(m)
            ytMoreView = null
        }
        val cw = ytCardW()
        for (h in hits) {
            if (h.kind == "video" && Blocked.isBlocked(h)) continue
            if (ytOld() && h.kind == "video" && !SearchService.isSubQuery(ytQuery) && ((h.durationSec in 1..70) || h.title.contains("#short", true))) continue   // Old: an Shorts (tru khi dang xem video cua kenh/playlist: hien du)
            if (!ytShown.add(h.videoId)) continue
            val row: LinearLayout = ytRow?.takeIf { ytRowN < ytCols } ?: LinearLayout(this).also {
                it.orientation = LinearLayout.HORIZONTAL
                ytGrid.addView(it, lin(-1, -2, b = 12))
                ytRow = it
                ytRowN = 0
            }
            val cv = ytCard(h, ytCards.size, cw)
            row.addView(cv, lin(cw, -2, r = if (ytRowN < ytCols - 1) 14 else 0))
            ytCards.add(cv)
            ytRowN++
        }
        ytPrefetchTop()
    }

    private fun ytCard(h: SearchHit, idx: Int, cw: Int): View {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(p(8), p(8), p(8), p(10))
        focusable(c, box(PANEL, 18, 2, BORDER), box(FOCUS_CARD, 18, 4, CYAN))
        val tw = cw - p(16)
        val th = FrameLayout(this)
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(THUMB)
        th.addView(iv, FrameLayout.LayoutParams(-1, -1))
        val isPl = h.kind == "playlist"
        if (h.durationSec > 0 || isPl) {
            val d = lbl(if (isPl) (if (h.count > 0) "☰ ${h.count} video" else "☰ Playlist") else mmss(h.durationSec * 1000L), 16, Color.WHITE, true)
            d.background = box(0xCC000000.toInt(), 6)
            d.setPadding(p(8), p(2), p(8), p(2))
            val dl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
            dl.setMargins(0, 0, p(8), p(8))
            th.addView(d, dl)
        }
        c.addView(th, LinearLayout.LayoutParams(tw, tw * 9 / 16))
        val big = ytOld()
        c.addView(lbl(h.title, if (big) 27 else 21, TXT, true, 2), lin(-1, -2, t = 10))
        val rp = ytResumeAt[h.videoId]
        c.addView(lbl(if (rp != null) "⏯ Xem tiếp từ ${mmss(rp)} · ${h.channel}" else h.channel, if (big) 23 else 18, if (rp != null) CYAN else MUTED, rp != null, 1), lin(-1, -2, t = 2))
        c.tag = CardTag(h, idx)
        Img.load(iv, if (h.thumb.isNotEmpty()) h.thumb else Util.thumb(h.videoId))
        c.setOnClickListener { ytPlay(h) }
        c.setOnLongClickListener { if (isPl) showPlaylistMenu(h) else showCardMenu(h); true }
        val pre = Runnable { if (h.kind == "video") core?.settings?.let { Resolver.prefetch(h.videoId, it.maxHeight) } }
        c.setOnFocusChangeListener { _, f ->
            if (f && ytCards.indexOf(c) >= ytCards.size - ytCols * 2) ytMoreFn?.invoke()
            if (f) c.postDelayed(pre, 60) else c.removeCallbacks(pre)   // dung lai >0,12s la giai ma san
        }
        return c
    }

    private fun ytRelCard(h: SearchHit, idx: Int): View {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.HORIZONTAL
        c.setPadding(p(8), p(8), p(8), p(8))
        focusable(c, box(Color.TRANSPARENT, 16), box(FOCUS_CARD, 16, 4, CYAN))
        val tw = p(236)
        val th = FrameLayout(this)
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(THUMB)
        th.addView(iv, FrameLayout.LayoutParams(-1, -1))
        if (h.durationSec > 0) {
            val d = lbl(mmss(h.durationSec * 1000L), 15, Color.WHITE, true)
            d.background = box(0xCC000000.toInt(), 6)
            d.setPadding(p(6), p(1), p(6), p(1))
            val dl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
            dl.setMargins(0, 0, p(6), p(6))
            th.addView(d, dl)
        }
        c.addView(th, LinearLayout.LayoutParams(tw, tw * 9 / 16))
        val tcol = LinearLayout(this)
        tcol.orientation = LinearLayout.VERTICAL
        tcol.addView(lbl(h.title, 20, TXT, true, 3), lin(-1, -2))
        tcol.addView(lbl(h.channel, 17, MUTED, false, 1), lin(-1, -2, t = 4))
        c.addView(tcol, lin(0, -2, 1f, l = 12))
        c.tag = CardTag(h, idx)
        Img.load(iv, if (h.thumb.isNotEmpty()) h.thumb else Util.thumb(h.videoId))
        c.setOnClickListener { ytPlayRelated(h) }
        c.setOnLongClickListener { if (ytOld()) showOldCardMenu(h) else showCardMenu(h); true }
        val pre = Runnable { if (h.kind == "video") core?.settings?.let { Resolver.prefetch(h.videoId, it.maxHeight) } }
        c.setOnFocusChangeListener { _, f -> if (f) c.postDelayed(pre, 60) else c.removeCallbacks(pre) }
        return c
    }

    // ---- Cac tab: Trang chu | Yeu thich | Dang ky | Thu vien

    private fun ytOpenTab(key: String) {
        val c = core ?: return
        if (key.startsWith("pin:")) {
            val pn = pins.firstOrNull { "pin:" + it.name.lowercase() == key }
            if (pn != null) { ytOpenPin(pn); return }
            ytTab = "favs"
            ytOpenTab("favs")
            return
        }
        if (ytOld() && (key == "hot" || key == "music" || key == "anime" || key == "game" || key == "news" || key == "tech" || key == "live")) { ytOpenTab("home"); return }
        ytTab = key
        if (key == "home") ytHomeKey = "home"
        ytLeaveWatch(false)
        hideSuggest()
        ytRenderNav()
        val sp = c.settings.sp
        val gen = ytStart()
        when (key) {
            "home" -> {
                ytSetChips(emptyList(), 0)   // chip da nam o hang tren cung
                if (ytOld()) {
                    val rs = ResumeStore.load(sp)
                    if (rs.isNotEmpty()) {
                        for (r in rs) ytResumeAt[r.hit.videoId] = r.posMs
                        ytAppend(rs.map { it.hit })
                    }
                }
                ytLoadForYou(gen)
            }
            "favs" -> {
                val items = ArrayList<Pair<String, () -> Unit>>()
                items.add("Video" to { ytOpenTab("favs") })
                for (f in favChannels.take(12)) items.add(f.name to { ytRunSearch("ch:" + f.videoId, true) })
                for (fp in favPls.take(8)) items.add("☰ " + fp.name to { ytShowPlaylist(fp) })
                ytSetChips(items, 0)
                ytStatus.text = if (favs.isEmpty()) "Chưa có video yêu thích — giữ OK trên video để thêm" else "Yêu thích · ${favs.size} video · giữ OK: menu"
                ytAppend(ArrayList(favs))
            }
            "subs" -> {
                val items = ArrayList<Pair<String, () -> Unit>>()
                items.add("Mới nhất" to { ytOpenTab("subs") })
                val seen = HashSet<String>()
                for (f in favChannels) if (seen.add(TextNorm.norm(f.name))) items.add(f.name to { ytRunSearch("ch:" + f.videoId, true) })
                for (s in Subs.load(sp).take(40)) if (seen.add(TextNorm.norm(s.name))) items.add(s.name to { ytRunSearch("uc:" + s.id, true) })
                ytSetChips(items.take(30), 0)
                ytLoadSubsFeed(gen)
            }
            "lib" -> {
                ytLibChips(0)
                val hs = PlayHistory.recent(80).map { it.toHit() }
                ytStatus.text = if (hs.isEmpty()) "Chưa có lịch sử xem" else "Thư viện · video xem gần đây"
                ytAppend(hs)
            }
        }
        // dua con tro ve nut cua tab dang mo
        val nb = ytNavBtns[key]
        val cf = currentFocus
        if (nb != null && (cf == null || ytCards.contains(cf))) nb.post { nb.requestFocus() }
    }

    /** Chip the loai o hang tren cung: 0 Danh cho ban, 1 Thinh hanh, 2 Am nhac, 3 Tro choi, 4 Cong nghe, 5 Truc tiep, 6 Hoat hinh, 7 Tin tuc. */
    private fun ytHomeChip(i: Int) {
        ytTab = "home"
        ytHomeKey = ytHomeKeys[i]
        ytLeaveWatch(false)
        hideSuggest()
        ytRenderNav()
        ytSetChips(emptyList(), 0)
        val gen = ytStart()
        when (i) {
            0 -> ytLoadForYou(gen)
            1 -> ytLoadHot(gen)
            2 -> ytSearchGen(gen, "nhạc trẻ mới nhất")
            3 -> ytSearchGen(gen, "gameplay game hay nhất")
            4 -> ytSearchGen(gen, "công nghệ review điện thoại")
            5 -> ytSearchGen(gen, "live trực tiếp")
            6 -> ytSearchGen(gen, "phim hoạt hình hay nhất")
            else -> ytSearchGen(gen, "tin tức mới nhất hôm nay")
        }
    }

    private fun ytLibChips(sel: Int) {
        ytSetChips(listOf(
            "Xem gần đây" to { ytOpenTab("lib") },
            "Xem nhiều nhất" to {
                ytLibChips(1)
                ytStart()
                val hs = PlayHistory.top(80, 1, emptySet()).map { it.toHit() }
                ytStatus.text = if (hs.isEmpty()) "Chưa có lịch sử xem" else "Thư viện · xem nhiều nhất"
                ytAppend(hs)
            }
        ), sel)
    }

    private fun ytShowPlaylist(fp: FavPlaylist) {
        if (fp.plId.isNotEmpty()) {
            ytRunSearch("pl:" + fp.plId, true)
            return
        }
        ytLeaveWatch(false)
        ytStart()
        ytStatus.text = fp.name + " · " + fp.items.size + " video"
        ytAppend(fp.items)
    }

    private fun ytLoadForYou(gen: Int) {
        ytLoading = true
        ytHasMore = true
        ytStatus.text = "Gợi ý theo thói quen xem của bạn…"
        val pager = sharedForYou()
        ytMoreFn = { if (ytHasMore && !ytLoading && gen == ytGen) ytForYouMore(gen, pager, false) }
        ytForYouMore(gen, pager, true)
    }

    private fun ytForYouMore(gen: Int, pager: HomeFeed.ForYouPager, first: Boolean) {
        ytLoading = true
        ytJob = scope.launch {
            try {
                val hits = withContext(Dispatchers.IO) { pager.next(if (first) 16 else 12) }
                if (gen != ytGen) return@launch
                ytAppend(hits)
                ytHasMore = hits.isNotEmpty()
                ytStatus.text = if (ytCards.isEmpty()) "Chưa có gợi ý — hãy gõ tên video vào ô tìm kiếm" else "Dành cho bạn · giữ OK: menu"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gen == ytGen) {
                    ytHasMore = ytCards.isNotEmpty()   // con video thi giu nut "Tai them" de thu lai
                    ytStatus.text = "Lỗi mạng, bấm Trang chủ để thử lại"
                }
            } finally {
                if (gen == ytGen) { ytLoading = false; ytUpdateMore() }
            }
        }
    }

    private fun ytLoadHot(gen: Int) {
        val sp = core?.settings?.sp ?: return
        ytLoading = true
        ytStatus.text = "Đang tải video thịnh hành…"
        ytJob = scope.launch {
            try {
                val hits = withContext(Dispatchers.IO) { HomeFeed.hotVideos(sp) }
                if (gen != ytGen) return@launch
                ytAppend(hits)
                ytStatus.text = if (ytCards.isEmpty()) "Không tải được video thịnh hành" else "Thịnh hành trên YouTube · giữ OK: menu"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gen == ytGen) ytStatus.text = "Lỗi mạng"
            } finally {
                if (gen == ytGen) { ytLoading = false; ytUpdateMore() }
            }
        }
    }

    private fun ytLoadSubsFeed(gen: Int) {
        val c = core ?: return
        val sp = c.settings.sp
        val fc = ArrayList(favChannels)
        val cached = HomeFeed.cachedFeed(sp)
        if (cached != null) ytAppend(cached.hits)
        if (!HomeFeed.hasFeedSources(sp, fc)) {
            ytStatus.text = "Chưa có kênh đăng ký — giữ OK trên video → Đăng ký kênh, hoặc nhập Takeout trong Cài đặt"
            return
        }
        ytStatus.text = if (cached != null) "Video mới từ kênh đăng ký · đang cập nhật…" else "Đang tải video mới từ kênh đăng ký…"
        if (cached != null && cached.fresh()) {
            ytStatus.text = "Video mới từ kênh đăng ký · giữ OK: menu"
            return
        }
        ytLoading = true
        ytJob = scope.launch {
            try {
                val hits = withContext(Dispatchers.IO) { HomeFeed.buildFeed(sp, fc) { _ -> } }
                if (gen != ytGen) return@launch
                if (hits.isNotEmpty()) {
                    ytClear()
                    ytAppend(hits)
                }
                ytStatus.text = if (ytCards.isEmpty()) "Chưa có video mới từ các kênh" else "Video mới từ kênh đăng ký · giữ OK: menu"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gen == ytGen) ytStatus.text = "Lỗi mạng"
            } finally {
                if (gen == ytGen) { ytLoading = false; ytUpdateMore() }
            }
        }
    }

    // ---- Tim kiem trong che do YOUTUBE (khong tu them chu karaoke)

    private fun ytRunSearch(q: String, keepChips: Boolean = false) {
        ytLeaveWatch(false)
        val gen = ytStart()
        if (!keepChips) {
            ytTab = "search"
            ytRenderNav()
            ytSetChips(emptyList(), -1)
        }
        ytSearchGen(gen, q)
    }

    private fun ytSearchGen(gen: Int, q: String) {
        ytQuery = q
        ytPage = 0
        ytHasMore = true
        ytLoading = true
        ytStatus.text = "Đang tải…"
        ytMoreFn = { ytMoreSearch(gen) }
        ytJob = scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { SearchService.search(q, 0, false) }
                if (gen != ytGen) return@launch
                ytAppend(r.first)
                ytHasMore = r.second
                ytStatus.text = if (ytCards.isEmpty()) "Không tìm thấy kết quả" else ytTitleFor(q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gen == ytGen) {
                    ytHasMore = false
                    ytStatus.text = "Lỗi: " + (e.message ?: "mạng").take(80)
                }
            } finally {
                if (gen == ytGen) { ytLoading = false; ytUpdateMore() }
            }
            // Trang dau bi loc het (Old an Shorts, video bi chan...) ma YouTube con ket qua -> tai tiep ngay, khong doi bam
            if (gen == ytGen && ytHasMore && ytCards.isEmpty()) ytMoreSearch(gen)
        }
    }

    private fun ytTitleFor(q: String): String = when {
        q.startsWith("ch:") || q.startsWith("uc:") -> "Video của kênh · giữ OK: menu"
        q.startsWith("pl:") -> "Danh sách phát · giữ OK: menu"
        q.startsWith("rel:") -> "Giống video này · giữ OK: menu"
        else -> "Kết quả cho “$q” · giữ OK: menu"
    }

    private fun ytMoreSearch(gen: Int) {
        if (ytLoading || !ytHasMore || gen != ytGen) return
        ytLoading = true
        ytUpdateMore()
        val q = ytQuery
        ytJob = scope.launch {
            try {
                // Tai tiep cho toi khi them duoc it nhat 1 the moi (trang bi loc het thi sang trang ke), hoac het ket qua that su.
                val before = ytCards.size
                var fails = 0
                while (gen == ytGen) {
                    val pg = ytPage + 1
                    val r = try {
                        withContext(Dispatchers.IO) { SearchService.search(q, pg, false) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // loi mang thoang qua: thu lai vai lan, van het thi GIU hasMore (cuon/di chuyen se thu lai), khong chot "het ket qua"
                        if (++fails >= 3) return@launch
                        delay(1500L * fails)
                        continue
                    }
                    if (gen != ytGen) return@launch
                    fails = 0
                    ytPage = pg
                    ytAppend(r.first)
                    ytHasMore = r.second
                    ytUpdateMore()
                    if (!r.second || ytCards.size > before) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // giu ytHasMore de lan cuon sau tai lai
            } finally {
                if (gen == ytGen) { ytLoading = false; ytUpdateMore() }
            }
        }
    }

    /** Nhap o tim kiem tren thanh tren cung khi dang o che do YOUTUBE. */
    private fun ytSearchFromBar(q: String) {
        val c = core ?: return
        if (q.contains("youtu") && Util.parseVideoId(q) != null) {
            addFromLink(q)
            return
        }
        PlaylistLink.parse(q)?.let { id ->
            ytRunSearch("pl:" + id)
            return
        }
        SearchHistory.add(c.settings.sp, q)
        ytRunSearch(q)
    }

    // ---- Trang xem video: video lon ben trai, video lien quan ben phai

    private fun ytPlay(h: SearchHit) {
        if (core == null) return
        if (chanLoopName != null && !h.channel.equals(chanLoopName, true)) stopChannelLoop()
        if (h.kind == "playlist") {
            ytRunSearch("pl:" + h.videoId, true)
            return
        }
        hideSuggest()
        if (!ytWatching) ytReturnFocus = currentFocus
        ytPlayAt = SystemClock.elapsedRealtime()
        ytLastCur = h.videoId
        ytEnterWatch(h)
        playNowItem(h.videoId, h.title, h.channel, h.durationSec)
        ytLoadRelatedLater(h)
        ytResumeSeek(h)
        ytChannelAutoplay(h)
    }

    /** Old: bam video xem do thi xem tiep dung cho cu. */
    private fun ytResumeSeek(h: SearchHit) {
        val rp = ytResumeAt.remove(h.videoId) ?: return
        if (rp < 3000L) return
        scope.launch {
            repeat(30) {
                delay(500)
                val c = core ?: return@launch
                if (c.controller.currentItem()?.videoId == h.videoId && c.controller.ui.value.state == PState.PLAYING) {
                    c.controller.seekTo(maxOf(0L, rp - 2000L), 0L)
                    return@launch
                }
            }
        }
    }

    /** Old: dang xem video cua kenh da ghim -> het bai tu qua bai khac cua CHINH kenh do (khong nhay sang kenh la). */
    private fun ytChannelAutoplay(h: SearchHit) {
        if (!ytOld() || chanLoopName != null) return
        val pin = pinOf(h.channel) ?: return
        val c = core ?: return
        scope.launch {
            delay(2500)
            val list: List<SearchHit> = try {
                withContext(Dispatchers.IO) { SearchService.search("ch:" + pin.videoId, 0, false).first }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                return@launch
            }
            if (!ytOld() || c.controller.currentItem()?.videoId != h.videoId) return@launch
            val vids = list.filter { it.kind == "video" && it.videoId != h.videoId && it.durationSec !in 1..70 }.take(15)
            if (vids.isEmpty()) return@launch
            c.controller.clearQueue()
            c.controller.addMany(vids, "TV")
        }
    }

    /** Luu vi tri dang xem (chi may nay) de lan sau o Trang chu Old bam la xem tiep. */
    private fun ytSaveResume(force: Boolean) {
        val c = core ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - resumeSavedAt < 10_000L) return
        resumeSavedAt = now
        val cur = c.controller.currentItem() ?: return
        if (cur.videoId.startsWith("local:")) return
        val st = c.controller.ui.value.state
        if (st != PState.PLAYING && st != PState.PAUSED) return
        val pos = try { c.controller.progress()[0] } catch (e: Throwable) { return }
        ResumeStore.put(c.settings.sp, SearchHit(cur.videoId, cur.title, cur.channel, cur.durationSec), pos, cur.durationSec)
    }

    /**
     * Bam video o cot "VIDEO LIEN QUAN": chi doi video trong khung phat (tieu de + phat),
     * giu nguyen trang xem, danh sach lien quan va con tro de chon tiep bai khac.
     */
    private fun ytPlayRelated(h: SearchHit) {
        if (core == null) return
        if (!ytWatching) { ytPlay(h); return }
        ytPlayAt = SystemClock.elapsedRealtime()
        ytLastCur = h.videoId
        ytWTitle.text = h.title
        ytWChan.text = h.channel
        playNowItem(h.videoId, h.title, h.channel, h.durationSec)
        ytChannelAutoplay(h)
    }

    private fun ytEnterWatch(h: SearchHit) {
        ytWatching = true
        ytWTitle.text = h.title
        ytWChan.text = h.channel
        ytListView.visibility = View.GONE
        ytWatchView.visibility = View.VISIBLE
        videoBox.visibility = View.VISIBLE
        ytWatchView.post { applyVideoBox(); fitSurface() }
        ytPlayBtn.post { ytPlayBtn.requestFocus() }
    }

    private fun ytLeaveWatch(pause: Boolean) {
        if (!ytWatching) return
        ytSaveResume(true)
        ytWatching = false
        ytWatchView.visibility = View.GONE
        ytListView.visibility = View.VISIBLE
        if (ytMode) videoBox.visibility = View.GONE
        if (pause) core?.controller?.pause()
        val back = ytReturnFocus
        val tgt: View? = if (back != null && back.isAttachedToWindow && ytCards.contains(back)) back else (ytCards.firstOrNull() ?: ytNavBtns[ytTab])
        tgt?.post { tgt.requestFocus() }
    }

    /** Cho video chay truoc (~1,5s) roi moi tai danh sach lien quan, de mang uu tien giai ma + phat. */
    private fun ytLoadRelatedLater(h: SearchHit) {
        ytRelFor = h.videoId
        ytRelBox.removeAllViews()
        scope.launch {
            delay(1200)
            if (ytRelFor == h.videoId && ytWatching) ytLoadRelated(h)
        }
    }

    private fun ytLoadRelated(h: SearchHit) {
        ytRelFor = h.videoId
        ytRelBox.removeAllViews()
        if (h.videoId.startsWith("local:")) return
        val id = h.videoId
        scope.launch {
            val list: List<SearchHit> = try {
                withContext(Dispatchers.IO) { SearchService.related(id, 30) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emptyList()
            }
            if (!ytWatching || ytRelFor != id) return@launch
            ytRelBox.removeAllViews()
            var i = 0
            for (r in list) {
                if (r.kind != "video" || r.videoId == id || Blocked.isBlocked(r)) continue
                ytRelBox.addView(ytRelCard(r, i++), lin(-1, -2, b = 10))
            }
            if (ytRelBox.childCount == 0) ytRelBox.addView(lbl("Chưa có video liên quan", 20, MUTED), lin(-1, -2, l = 8))
            // lay san link 3 video dau de bam la phat ngay
            core?.settings?.maxHeight?.let { mh -> list.filter { it.kind == "video" && it.videoId != id }.take(3).forEach { Resolver.prefetch(it.videoId, mh) } }
        }
    }

    /** Cap nhat tieu de / nut theo bai dang phat (tu chuyen bai thi video lien quan doi theo). */
    private fun ytSyncWatch() {
        if (!ytWatching || !::ytWTitle.isInitialized) return
        ytSaveResume(false)
        val cur = core?.controller?.currentItem() ?: return
        if (ytWTitle.text.toString() != cur.title && cur.title.isNotBlank()) ytWTitle.text = cur.title
        if (ytWChan.text.toString() != cur.channel) ytWChan.text = cur.channel
        if (cur.videoId != ytLastCur && SystemClock.elapsedRealtime() - ytPlayAt > 2500L) {
            ytLastCur = cur.videoId
            if (cur.videoId != ytRelFor) ytLoadRelated(SearchHit(cur.videoId, cur.title, cur.channel, cur.durationSec))
        }
    }

    // ------------------------------------------------------------------ Vong nut nhanh (di theo con tro)

    private fun isQuickKey(k: Int) = k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_CHANNEL_UP

    private fun quickBarOpen(): Boolean = ::quickBar.isInitialized && quickBar.visibility == View.VISIBLE

    /** Vong tron 7 nut quanh 1 nut giua; tam vong dat ngay tai o dang chon. */
    private fun buildQuickBar() {
        class Spec(val icon: String?, val emoji: String?, val bg: Int, val name: String, val act: () -> Unit)
        val specs: List<Spec> = if (ytMode) listOf(
            Spec("search", null, 0xFFC62828.toInt(), "Tìm kiếm") { editBox.requestFocus() },
            Spec(null, "🏠", 0xFF5E35B1.toInt(), "Trang chủ") { ytOpenTab("home") },
            Spec("heart", null, 0xFFC2185B.toInt(), "Yêu thích") { ytOpenTab("favs") },
            Spec(null, "🔔", 0xFF00838F.toInt(), "Đăng ký") { ytOpenTab("subs") },
            Spec(null, "📚", 0xFF6D4C41.toInt(), "Thư viện") { ytOpenTab("lib") },
            Spec(null, "👴", if (oldMode) 0xFFE53935.toInt() else 0xFF6A6A80.toInt(), if (oldMode) "Old: đang BẬT" else "Old: đang TẮT") { setOld(!oldMode) },
            Spec("gear", null, 0xFFEF6C00.toInt(), "Cài đặt") { showSettings() },
            Spec("swap", null, 0xFF8E24AA.toInt(), "Chế độ") { showModeMenu() }
        ) else listOf(
            Spec("search", null, 0xFFC62828.toInt(), "Tìm kiếm") { editBox.requestFocus() },
            Spec("heart", null, 0xFFC2185B.toInt(), "Yêu thích") { showFavorites() },
            Spec(null, "🕘", 0xFF6D4C41.toInt(), "Bài đã phát") { showPlayedLog() },
            Spec("queue", null, 0xFF3949AB.toInt(), "Ẩn / hiện hàng đợi") {
                toggleQueuePanel(quickBarPrev?.takeIf { it.isAttachedToWindow })
            },
            Spec("gear", null, 0xFFEF6C00.toInt(), "Cài đặt") { showSettings() },
            Spec("power", null, 0xFF455A64.toInt(), "Tắt màn hình") { blackoutOn() },
            Spec(null, "🏠", 0xFF5E35B1.toInt(), "Trang chủ") { showHome() },
            Spec("dice", null, 0xFF00897B.toInt(), "Phát ngẫu nhiên") { startRandomPlay() },
            Spec("karaoke", null, 0xFFE53935.toInt(), "Karaoke") { toggleKaraokeFromTv() },
            Spec("swap", null, 0xFF8E24AA.toInt(), "Chế độ") { showModeMenu() }
        )
        val r = if (specs.size > 8) p(128) else p(112)
        val bs = p(64)
        val pad = p(14)
        qbSize = 2 * r + bs + 2 * pad
        quickBar = FrameLayout(this)
        quickBar.background = box(0xE6101018.toInt(), 600, 3, CYAN)
        quickBar.elevation = p(16).toFloat()
        quickBar.visibility = View.GONE

        // Nut giua: hien ten nut dang chon; bam OK khi chua chon = dong vong
        qbHub = FrameLayout(this)
        focusable(qbHub, box(PANEL2, 60, 3, BORDER), box(FOCUS, 60, 4, CYAN))
        qbHubTv = lbl("", 15, TXT, true, 2)
        qbHubTv.gravity = Gravity.CENTER
        qbHub.addView(qbHubTv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        qbHub.contentDescription = "Đóng"
        qbHub.setOnClickListener { hideQuickBar(true) }
        val hs = p(88)
        quickBar.addView(qbHub, FrameLayout.LayoutParams(hs, hs).also {
            it.leftMargin = qbSize / 2 - hs / 2
            it.topMargin = qbSize / 2 - hs / 2
        })

        specs.forEachIndexed { i, sp ->
            val ang = Math.toRadians(-90.0 + i * 360.0 / specs.size)
            val dx = (r * Math.cos(ang)).toFloat()
            val dy = (r * Math.sin(ang)).toFloat()
            val b = FrameLayout(this)
            focusable(b, box(sp.bg, 40), box(sp.bg, 40, 4, CYAN))
            if (sp.emoji != null) {
                val tv = lbl(sp.emoji, 30, Color.WHITE, true)
                tv.gravity = Gravity.CENTER
                b.addView(tv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            } else {
                b.addView(IconView(this, sp.icon ?: "dot", Color.WHITE), FrameLayout.LayoutParams(p(32), p(32), Gravity.CENTER))
            }
            b.contentDescription = sp.name
            if (sp.name == "Karaoke") {
                karaokeBtns.add(Pair(b, 40))
                skinKaraoke(b, karaokeOn, 40)
            }
            b.setOnClickListener {
                hideQuickBar(true)
                sp.act()
            }
            b.setOnFocusChangeListener { _, has -> if (has) qbHubTv.text = sp.name }
            quickBar.addView(b, FrameLayout.LayoutParams(bs, bs).also {
                it.leftMargin = (qbSize / 2 + dx - bs / 2f).toInt()
                it.topMargin = (qbSize / 2 + dy - bs / 2f).toInt()
            })
            quickBarBtns.add(b)
            radialPos.add(floatArrayOf(dx, dy))
        }
        root.addView(quickBar, FrameLayout.LayoutParams(qbSize, qbSize, Gravity.TOP or Gravity.START))
    }

    private fun showQuickBar() {
        if (!::quickBar.isInitialized || quickBarOpen() || isBlackout() || dialogs > 0) return
        val f = currentFocus
        quickBarPrev = if (f != null && f.isShown) f else null
        qbHubTv.text = "Bấm mũi tên"
        quickBar.alpha = 0f
        quickBar.visibility = View.VISIBLE
        quickBar.bringToFront()
        quickBar.post {
            placeQuickBar(quickBarPrev)
            quickBar.alpha = 1f
            qbHub.requestFocus()
        }
        rearmQuickBar()
    }

    /** Dat tam vong tron tai tam o dang chon; sat mep man hinh thi vong tu dich vao trong. */
    private fun placeQuickBar(f: View?) {
        val m = p(8)
        val rl = IntArray(2)
        root.getLocationOnScreen(rl)
        var cx = root.width / 2
        var cy = root.height / 2
        if (f != null && f.width > 0) {
            val fl = IntArray(2)
            f.getLocationOnScreen(fl)
            cx = fl[0] - rl[0] + f.width / 2
            cy = fl[1] - rl[1] + f.height / 2
        }
        quickBar.x = (cx - qbSize / 2).coerceIn(m, maxOf(m, root.width - qbSize - m)).toFloat()
        quickBar.y = (cy - qbSize / 2).coerceIn(m, maxOf(m, root.height - qbSize - m)).toFloat()
    }

    private fun rearmQuickBar() {
        root.removeCallbacks(quickBarHide)
        root.postDelayed(quickBarHide, 7000L)
    }

    private fun hideQuickBar(restore: Boolean) {
        if (!quickBarOpen()) return
        root.removeCallbacks(quickBarHide)
        quickBar.visibility = View.GONE
        if (restore) {
            val prev = quickBarPrev
            if (prev != null && prev.isAttachedToWindow && prev.isShown) prev.requestFocus()
        }
    }

    /**
     * Mui ten (dx, dy) tren vong: tu nut giua thi nhay thang toi nut nam o huong do;
     * dang o 1 nut thi sang nut gan nhat theo huong do (khong phai di vong tung nut).
     */
    private fun radialMove(dx: Int, dy: Int) {
        val cur = quickBarBtns.indexOfFirst { it.hasFocus() }
        val cx = if (cur >= 0) radialPos[cur][0] else 0f
        val cy = if (cur >= 0) radialPos[cur][1] else 0f
        var best = -1
        var bestScore = Float.MAX_VALUE
        for (i in quickBarBtns.indices) {
            if (i == cur) continue
            val rx = radialPos[i][0] - cx
            val ry = radialPos[i][1] - cy
            val along = rx * dx + ry * dy
            val perp = Math.abs(rx * dy - ry * dx)
            val score: Float
            if (cur >= 0) {
                if (along <= 1f) continue
                score = along + 2f * perp
            } else {
                if (along <= 1f) continue
                score = -along + 0.6f * perp
            }
            if (score < bestScore) { bestScore = score; best = i }
        }
        if (best >= 0) quickBarBtns[best].requestFocus()
        else if (cur >= 0) qbHub.requestFocus() // het nut theo huong do: ve nut giua
    }

    // ---- Di chuyen remote chinh xac giua: Mix / Goi y -> chip Tim nhanh -> chip loc (goi y tim kiem) -> luoi ket qua ----

    private fun onScreenFocusable(v: View): Boolean {
        if (!v.isShown || !v.isFocusable || v.width <= 0) return false
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return loc[0] + v.width > 0 && loc[0] < resources.displayMetrics.widthPixels
    }

    private fun xCenter(v: View): Int {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return loc[0] + v.width / 2
    }

    private fun nearestX(from: View, list: List<View>): View? =
        list.filter { onScreenFocusable(it) }.minByOrNull { Math.abs(xCenter(it) - xCenter(from)) }

    private fun filterChipViews(): List<View> =
        if (::filterScroll.isInitialized && filterScroll.visibility == View.VISIBLE)
            (0 until filterRow.childCount).map { filterRow.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
        else emptyList()

    private fun homeHeadShown(): Boolean = ::homeHead.isInitialized && homeHead.visibility == View.VISIBLE && homeHead.childCount > 0

    private fun headButtons(): List<View> = listOfNotNull(homeHeadMix, homeHeadFy)

    /**
     * Phim ↑/↓ o vung dau trang. Tra ve true neu da tu chuyen focus. Truoc day sau khi bam chip Tim nhanh, remote khong len lai duoc
     * Mix cua toi / Tim nhanh (bi nhay vao thanh tim kiem hoac ket), nay chuyen focus theo thu tu co dinh, khong phu thuoc cach Android doan.
     */
    private fun navTopZone(up: Boolean): Boolean {
        if (ytMode) {
            // Che do YOUTUBE: o tim kiem / nut XOA / nut TIM bam ↓ -> nhay thang xuong dong goi y dau tien
            // (neu khong Android se chon hang chip ben duoi, va bang goi y bi dong lai)
            if (up || !suggestVisible) return false
            val yf = currentFocus ?: return false
            if (!(searchEt.hasFocus() || yf === editBox || barFocus.indexOf(yf) in 1..3)) return false
            val l = ArrayList<View>()
            suggestBox.addFocusables(l, View.FOCUS_DOWN)
            val vis = l.filter { it.isShown && it.width > 0 }
            val topY = vis.minOfOrNull { v -> val loc = IntArray(2); v.getLocationOnScreen(loc); loc[1] } ?: return false
            val first = vis.filter { v -> val loc = IntArray(2); v.getLocationOnScreen(loc); loc[1] == topY }
            val tgt = nearestX(yf, first) ?: first.firstOrNull() ?: return false
            tgt.requestFocus()
            return true
        }
        val f = currentFocus ?: return false
        if (searchEt.hasFocus() || suggestVisible && (f.parent === suggestBox || f.tag == "sugg")) return false
        val fChips = filterChipViews()
        val head = homeHeadShown()
        val inGrid = isInResultArea(f)
        val target: View? = when {
            !up && suggestVisible && barFocus.indexOf(f) in 1..3 -> {
                // vua vao o tim kiem, bang chip + goi y hien ra: ↓ xuong thang hang chip dau tien (roi tiep tuc ↓ chon cac goi y ben duoi)
                val l = ArrayList<View>()
                suggestBox.addFocusables(l, View.FOCUS_DOWN)
                val vis = l.filter { it.isShown && it.width > 0 }
                val topY = vis.minOfOrNull { v -> val loc = IntArray(2); v.getLocationOnScreen(loc); loc[1] }
                val first = vis.filter { v -> val loc = IntArray(2); v.getLocationOnScreen(loc); loc[1] == topY }
                nearestX(f, first) ?: first.firstOrNull()
            }
            up && (inGrid || f === moreView) -> {
                val nx = f.focusSearch(View.FOCUS_UP)
                if (nx != null && (nx === f || isInResultArea(nx))) null
                else nearestX(f, fChips) ?: if (head) nearestX(f, homeChips) ?: homeHeadMix else null
            }
            up && fChips.contains(f) -> if (head) nearestX(f, homeChips) ?: homeHeadMix else null
            up && homeChips.contains(f) -> nearestX(f, headButtons()) ?: homeHeadMix
            !up && headButtons().contains(f) -> nearestX(f, homeChips)
            !up && homeChips.contains(f) -> when {
                homeMode -> null // Trang chu: de Android chon (hang ca si / bai nghe gan day)
                fChips.isNotEmpty() -> nearestX(f, fChips)
                else -> nearestX(f, cardViews.take(maxOf(1, effCols()))) ?: cardViews.firstOrNull()
            }
            !up && fChips.contains(f) -> nearestX(f, cardViews.take(maxOf(1, effCols()))) ?: cardViews.firstOrNull()
            else -> null
        }
        if (target == null || target === f) return false
        target.requestFocus()
        return true
    }

    /** Phim phong to video ngay lap tuc (nhan lan nua thi thu nho vi moi phim deu thu nho). */
    private fun isZoomKey(k: Int) = k == KeyEvent.KEYCODE_INFO || k == KeyEvent.KEYCODE_PROG_YELLOW

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val c = core
        if (isZoomKey(keyCode) && event.repeatCount == 0) {
            val st = lastUi.state
            if (st == PState.PLAYING || st == PState.PAUSED) enterFullscreen()
            else toast("Chưa có video đang phát")
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_PROG_BLUE && event.repeatCount == 0) {
            val tag = currentFocus?.tag
            if (tag is CardTag && tag.hit.kind != "playlist") downloadHit(tag.hit) else downloadCurrent()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            when (val tag = currentFocus?.tag) {
                is CardTag -> if (tag.hit.kind == "playlist") showPlaylistMenu(tag.hit) else showCardMenu(tag.hit)
                is PlTag -> showFavPlMenu(tag.fp)
                is QueueTag -> removeQueueItem(tag.item)
                else -> showSettings()
            }
            return true
        }
        if (c != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (lastUi.state == PState.PAUSED) c.controller.resume() else c.controller.pause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { c.controller.resume(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { c.controller.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { c.controller.skip(); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ------------------------------------------------------------------ WebView + IframeHost (Backend B, giu nguyen)

    private fun ensureWeb(): WebView? {
        web?.let { return it }
        if (webFailed) return null
        return try {
            val w = WebView(this)
            w.visibility = View.GONE
            w.setBackgroundColor(Color.BLACK)
            val ws = w.settings
            ws.javaScriptEnabled = true
            ws.domStorageEnabled = true
            ws.mediaPlaybackRequiresUserGesture = false
            ws.allowFileAccess = false
            ws.allowContentAccess = false
            ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            w.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.isForMainFrame

                override fun onPageFinished(view: WebView, url: String?) {
                    pageReady = true
                    view.evaluateJavascript("kSubs($subsOffWanted)", null)
                    pendingJs?.let { view.evaluateJavascript(it, null) }
                    pendingJs = null
                }
            }
            w.addJavascriptInterface(Bridge(), "KBridge")
            w.isFocusable = false
            videoBox.addView(w, 1, FrameLayout.LayoutParams(-1, -1))
            val html = assets.open("player.html").bufferedReader().use { it.readText() }
            w.loadDataWithBaseURL("https://www.youtube.com/", html, "text/html", "utf-8", null)
            web = w
            w
        } catch (e: Throwable) {
            webFailed = true
            CrashLog.write(this, "WEBVIEW", e)
            null
        }
    }

    private fun js(code: String) {
        if (!pageReady) {
            pendingJs = code
            return
        }
        web?.evaluateJavascript(code, null)
    }

    override fun load(videoId: String, key: String, startSec: Int) {
        if (!Util.ID_RE.matches(videoId)) return
        watch?.stop()
        val w = ensureWeb()
        if (w == null) {
            core?.controller?.iframeEvent("error", key, 0, 0)
            return
        }
        w.visibility = View.VISIBLE
        js("kLoad('$videoId','${key.filter { it.isLetterOrDigit() || it == '-' }}',$startSec)")
    }

    private var watch: WatchPlayer? = null

    override fun loadWatch(videoId: String, key: String, startSec: Int) {
        if (!Util.ID_RE.matches(videoId)) return
        if (pageReady) web?.evaluateJavascript("kStop()", null)
        pendingJs = null
        web?.visibility = View.GONE
        val p = watch ?: WatchPlayer(this, videoBox, Bridge()).also { watch = it }
        if (!p.load(videoId, key.filter { it.isLetterOrDigit() || it == '-' }, startSec)) {
            core?.controller?.iframeEvent("error", key, 0, 0)
        }
    }

    override fun pause() { watch?.pause(); js("kPause()") }
    override fun resume() { watch?.resume(); js("kPlay()") }
    override fun seek(ms: Long) { watch?.seek(ms / 1000); js("kSeek(${ms / 1000})") }
    override fun setVolume(v: Int) { watch?.setVolume(v); js("kVol($v)") }
    private var subsOffWanted = true
    override fun setSubs(off: Boolean) {
        subsOffWanted = off
        if (pageReady) web?.evaluateJavascript("kSubs($off)", null)
    }
    override fun stop() {
        watch?.stop()
        if (pageReady) web?.evaluateJavascript("kStop()", null)
        web?.visibility = View.GONE
    }

    inner class Bridge {
        @JavascriptInterface
        fun state(key: String, st: String) {
            if (st == "stuck") {   // khung nhung dung o anh bia: cham vao nut Play
                runOnUiThread { web?.let { if (it.visibility == View.VISIBLE) tapCenter(it) } }
                return
            }
            core?.controller?.iframeEvent("ready", key, 0, 0)
        }

        @JavascriptInterface
        fun ended(key: String) {
            core?.controller?.iframeEvent("ended", key, 0, 0)
        }

        @JavascriptInterface
        fun error(key: String, code: Int) {
            core?.controller?.iframeEvent("error", key, code.toLong(), 0)
        }

        @JavascriptInterface
        fun pos(key: String, posMs: Double, durMs: Double) {
            core?.controller?.iframeEvent("pos", key, posMs.toLong(), if (durMs.isNaN()) 0L else durMs.toLong())
        }
    }
}
