package vn.savify.karaoke

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Implemented by the Activity (WebView + YouTube IFrame player, "Backend B"). */
interface IframeHost {
    fun load(videoId: String, key: String, startSec: Int)
    /** Mo trang xem YouTube day du (khong nhung): dung cho video bi chu kenh chan nhung. */
    fun loadWatch(videoId: String, key: String, startSec: Int)
    fun pause()
    fun resume()
    fun seek(ms: Long)
    fun setVolume(v: Int)
    fun setSubs(off: Boolean)
    fun stop()
}

data class UiState(
    val seq: Int = 0,
    val state: PState = PState.IDLE,
    val nowTitle: String? = null,
    val nextText: String? = null,
    val iframe: Boolean = false,
    val noCurrent: Boolean = true,
    val message: String? = null
)

/** Trang thai tim kiem DUNG CHUNG giua TV va remote dien thoai (source = "tv" | "remote"). */
data class SearchState(
    val version: Int = 0,
    val query: String = "",
    val source: String = "",
    val results: List<SearchHit> = emptyList(),
    val hasMore: Boolean = false,
    val page: Int = 0,
    val loading: Boolean = false,
    val error: String? = null
)

/**
 * Owns the queue + playback state machine. EVERYTHING here runs on the main thread.
 * HTTP threads must go through [onMain].
 */
class Controller(
    private val app: Context,
    val settings: Settings,
    private val scope: CoroutineScope
) {
    private val handler = Handler(Looper.getMainLooper())
    val ui = MutableStateFlow(UiState())

    /** Hieu ung cam xuc (tha tim, vo tay, phao giay...) tu remote -> TV. An toan goi tu luong HTTP. */
    val reactions = MutableSharedFlow<String>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    fun react(id: String) { reactions.tryEmit(id) }

    /** Moi lan doi am luong tu remote -> TV hien thanh am luong (gia tri 0..100). */
    val volumeEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Tin nhan chu chay tu remote -> man hinh TV (nguoi gui, noi dung). */
    /** Remote vua them/sua/xoa the loai -> TV nap lai danh sach tu SharedPreferences. */
    val catsChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Yeu thich bi doi tu remote -> TV nap lai. favVersion tang moi khi danh sach doi (remote dung de biet can tai lai). */
    val favsUpdated = MutableSharedFlow<Unit>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    var favVersion = 0
        private set
    fun bumpFavVersion() { favVersion++ }
    fun noteFavsChangedByRemote() { favVersion++; favsUpdated.tryEmit(Unit) }
    /** Vua nhap lich su (tu dien thoai hoac file) -> TV bao ket qua va nap lai trang chu. */
    val historyImported = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    fun message(sender: String, text: String) { messages.tryEmit(Pair(sender, text)) }

    // ---- che do karaoke dung chung TV <-> remote (mac dinh TAT moi lan mo app) ----
    val karaoke = MutableStateFlow(false)
    fun setKaraoke(on: Boolean) { karaoke.value = on }

    // ---- che do lap: 0 = tat, 1 = lap 1 bai, 2 = lap ca hang doi (bai vua phat xong quay ve cuoi hang doi) ----
    val repeatMode = MutableStateFlow(0)
    fun cycleRepeat(): Int {
        repeatMode.value = (repeatMode.value + 1) % 3
        return repeatMode.value
    }

    /** Am luong hien tai 0..100 (de thanh truot tren TV hien thi). */
    fun currentVolume(): Int = volume

    // ---- tim kiem dung chung TV <-> remote (an toan goi tu luong HTTP) ----
    val search = MutableStateFlow(SearchState())
    private val searchLock = Any()

    fun searchBegin(q: String, source: String) {
        synchronized(searchLock) {
            val o = search.value
            search.value = SearchState(o.version + 1, q, source, emptyList(), false, 0, true, null)
        }
    }

    fun searchLoadingMore() {
        synchronized(searchLock) {
            val o = search.value
            search.value = o.copy(version = o.version + 1, loading = true, error = null)
        }
    }

    fun searchDone(q: String, source: String, page: Int, hits: List<SearchHit>, hasMore: Boolean) {
        synchronized(searchLock) {
            val o = search.value
            val list = if (page > 0 && o.query == q) {
                o.results + hits.filter { h -> o.results.none { it.videoId == h.videoId } }
            } else hits
            search.value = SearchState(o.version + 1, q, source, list, hasMore, page, false, null)
        }
    }

    /** Tai them bi loi: giu nguyen ket qua + hasMore (de nguoi dung thu lai), chi bao loi. */
    fun searchMoreFail(q: String, msg: String) {
        synchronized(searchLock) {
            val o = search.value
            if (o.query != q) return
            search.value = o.copy(version = o.version + 1, loading = false, error = msg)
        }
    }

    fun searchFail(q: String, source: String, msg: String) {
        synchronized(searchLock) {
            val o = search.value
            search.value = SearchState(o.version + 1, q, source, if (o.query == q) o.results else emptyList(), false, o.page, false, msg)
        }
    }

    val player: ExoPlayer = ExoPlayer.Builder(
        app,
        // Sony/Bravia hay het bo giai ma phan cung (loi MediaCodec 0xfffffff4): tu chuyen sang bo giai ma khac thay vi bao loi
        androidx.media3.exoplayer.DefaultRenderersFactory(app)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
    )
        .setLoadControl(
            DefaultLoadControl.Builder()
                // dem CA BAI (toi da 30 phut / 80MB): mat mang giua chung van hat het bai; bat dau/tiep tuc phat van som
                .setBufferDurationsMs(1_800_000, 1_800_000, 350, 2_500)
                .setTargetBufferBytes(80 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        )
        .build().also { pl ->
            // Phu de (CC) theo Cai dat (mac dinh tat han)
            pl.trackSelectionParameters = pl.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, settings.subsOff)
                .setPreferredTextLanguage(null)
                .build()
        }

    // ---- state ----
    private val queue = ArrayList<QueueItem>()
    private var current: QueueItem? = null
    private var state = PState.IDLE
    private var queueVersion = 0
    // Am luong = am luong he thong (STREAM_MUSIC) de phim VOL tren remote TV va remote dien thoai luon dong bo.
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private fun sysFixed(): Boolean = try { audio.isVolumeFixed } catch (e: Exception) { false }
    // soft = am luong he thong khong doi duoc (TV/box bo qua setStreamVolume) -> app tu chinh am luong trong player.
    private var soft = false
    private fun useSoft(): Boolean = soft || sysFixed()
    private fun sysMax(): Int = try { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) } catch (e: Exception) { 15 }
    private fun sysUnits(): Int = try { audio.getStreamVolume(AudioManager.STREAM_MUSIC) } catch (e: Exception) { 0 }
    private fun sysPercent(): Int = (sysUnits() * 100f / sysMax()).roundToInt().coerceIn(0, 100)
    private var volume = if (sysFixed()) 100 else sysPercent()
    private var seq = 0

    private var sources: List<Src> = emptyList()
    private var srcIdx = 0
    private var lastItemId: String? = null
    private var reresolved = false
    private var stallRetries = 0
    private var resumeRetries = 0
    private var resumeBasePos = 0L
    private var consecutiveFails = 0
    private var exoFailStreak = 0
    private var halted = false
    private var userPaused = false
    private var autoPaused = false
    private var forceIframeItem: String? = null
    private var watchItem: String? = null
    private var curStage = 0

    /** Het link truc tiep -> IFrame -> trang xem YouTube. Tra ve false neu khong con cach nao. */
    private fun nextFallback(item: QueueItem, pos: Long): Boolean {
        if (settings.backend == "EXOPLAYER" || watchItem == item.itemId) return false
        if (Util.parseVideoId(item.videoId) != item.videoId) return false
        if (settings.backend == "AUTO" && forceIframeItem != item.itemId) forceIframeItem = item.itemId
        else watchItem = item.itemId
        playItem(item, pos)
        return true
    }
    private var fallbackHint = false
    private var netWait = false
    private var lastFailInfo: Throwable? = null
    private var failScreenShown = false

    private var resolveJob: Job? = null
    private var retryJob: Job? = null
    private var prefetchedId: String? = null

    // iframe backend
    var iframeHost: IframeHost? = null
    private var usingIframe = false
    private var iframePos = 0L
    private var iframeDur = 0L

    // seed
    private val seedPool = ArrayList<QueueItem>()
    private var seedFilling = false
    private var lastSeedId: String? = null

    // errors / actors
    private var errorSeq = 0
    private var errCode = ""
    private var errMsg = ""
    private var lastActor: String? = null
    private var lastActorAt = 0L

    // watchdog
    private var lastPos = -1L
    private var lastPosChangeAt = 0L

    private val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    // ------------------------------------------------------------------ threading

    fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val task = FutureTask<T>(Callable { block() })
        handler.post(task)
        try {
            return task.get(8, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            throw (e.cause ?: e)
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            try {
                onSystemVolumeChanged()
                tick()
                checkEndOffline()
                trackListening()
            } catch (e: Exception) {
                // never let the watchdog die
            }
            handler.postDelayed(this, 1000)
        }
    }

    // ---- lich su nghe: bai do nguoi dung chon va da phat >= 20 giay thi ghi vao PlayHistory ----
    private var listenId = ""
    private var listenSecs = 0
    private var listenDone = false
    private var logDone = false

    private fun trackListening() {
        val item = current ?: return
        if (item.itemId != listenId) {
            listenId = item.itemId
            listenSecs = 0
            listenDone = false
            logDone = false
        }
        if ((listenDone && logDone) || state != PState.PLAYING) return
        listenSecs++
        // nhat ky "Bai da phat": MOI bai YouTube phat qua 5 giay (ke ca bai tu phat khi hang doi trong)
        if (!logDone && listenSecs >= 5) {
            logDone = true
            if (Util.parseVideoId(item.videoId) == item.videoId) {
                PlayLog.record(item.videoId, item.title, item.channel, item.durationSec)
                val vid = item.videoId
                scope.launch(Dispatchers.IO) { YtAccountApi.markWatched(vid) }
            }
        }
        if (!listenDone && listenSecs >= 20) {
            listenDone = true
            // chi tinh bai nguoi dung chon (khong tinh bai tu phat luc hang doi trong) va chi video YouTube that
            if (item.source == "USER" && Util.parseVideoId(item.videoId) == item.videoId) {
                PlayHistory.record(item.videoId, item.title, item.channel, item.durationSec)
            }
        }
    }

    init {
        TvFallback.init(app)
        GoogleAccount.init(app)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (usingIframe) return
                if (playbackState == Player.STATE_READY && state == PState.RESOLVING && current != null) {
                    onStarted()
                } else if (playbackState == Player.STATE_ENDED) {
                    trackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                handleExoError(error)
            }
        })
    }

    private val volReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            handler.post { onSystemVolumeChanged() }
        }
    }

    // ---- Phim VOL cua remote vat ly (Bluetooth...) ----
    // Nhieu android box xu ly phim VOL ngay trong he thong nen app khong nhan duoc KeyEvent.
    // Dang ky 1 MediaSession "phat tu xa" co VolumeProvider: he thong se chuyen phim VOL +/- cho app,
    // app doi am luong (he thong hoac trong player) va hien thanh am luong.
    private var volSession: android.media.session.MediaSession? = null
    private var volProvider: android.media.VolumeProvider? = null

    private fun emitVolume() {
        try { volProvider?.currentVolume = volume } catch (e: Exception) { }
        volumeEvents.tryEmit(volume)
    }

    private fun startVolumeSession() {
        try {
            val prov = object : android.media.VolumeProvider(android.media.VolumeProvider.VOLUME_CONTROL_ABSOLUTE, 100, volume) {
                override fun onAdjustVolume(direction: Int) {
                    handler.post {
                        if (direction > 0) changeVolume(5) else if (direction < 0) changeVolume(-5)
                    }
                }

                override fun onSetVolumeTo(v: Int) {
                    handler.post { setVolumeAbs(v) }
                }
            }
            val sess = android.media.session.MediaSession(app, "YoutubePlayerVolume")
            sess.setPlaybackToRemote(prov)
            sess.setPlaybackState(
                android.media.session.PlaybackState.Builder()
                    .setActions(0L)
                    .setState(android.media.session.PlaybackState.STATE_PLAYING, 0L, 1f)
                    .build()
            )
            sess.isActive = true
            volProvider = prov
            volSession = sess
        } catch (e: Exception) {
        }
    }

    fun start() {
        PlayHistory.init(app)
        PlayLog.init(app)
        restore()
        // 8 giay sau khi mo app: do lich su YouTube (neu da dang nhap va "Luu lich su" dang bat)
        scope.launch {
            delay(8_000)
            withContext(Dispatchers.IO) {
                try { YtAccountApi.importHistory() } catch (e: Exception) { CrashLog.soft("GG-HISTORY", e) }
            }
        }
        try {
            val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(volReceiver, f, Context.RECEIVER_EXPORTED)
            else app.registerReceiver(volReceiver, f)
        } catch (e: Exception) {
        }
        applyPlayerVolume()
        startVolumeSession()
        handler.postDelayed(tickRunnable, 1000)
        startNext()
    }

    fun release() {
        try { app.unregisterReceiver(volReceiver) } catch (e: Exception) { }
        try { volSession?.release() } catch (e: Exception) { }
        volSession = null
        volProvider = null
        handler.removeCallbacksAndMessages(null)
        resolveJob?.cancel()
        retryJob?.cancel()
        try {
            player.release()
        } catch (e: Exception) {
        }
    }

    // ------------------------------------------------------------------ commands

    // ---- ham phuc vu giao dien TV (chay tren luong chinh) ----
    fun queueItems(): List<QueueItem> = ArrayList(queue)
    fun currentItem(): QueueItem? = current
    fun lastActorName(): String? = lastActor?.trim()?.takeIf { it.isNotEmpty() }

    /** [vi tri ms, tong ms] cua bai dang phat. */
    fun progress(): LongArray {
        if (usingIframe) return longArrayOf(iframePos, iframeDur)
        val ok = state == PState.PLAYING || state == PState.PAUSED
        val pos = if (ok) player.currentPosition else 0L
        var dur = player.duration
        if (dur == C.TIME_UNSET || dur <= 0) dur = (current?.durationSec ?: 0) * 1000L
        return longArrayOf(pos, dur)
    }

    /**
     * Chon bai tu man hinh TV. Neu dang phat bai goi y tu dong (hoac chua co bai) thi phat ngay.
     * priority = true -> len dau hang doi. Tra ve 0 = OK (phat ngay), 1 = da vao hang doi, 2 = da co trong hang doi, 3 = hang doi day.
     */
    fun addFromTv(videoId: String, title: String, channel: String, durationSec: Int, priority: Boolean): Int {
        val idle = current == null || current?.source == "SEED"
        return try {
            if (idle) {
                add(videoId, title, channel, durationSec, "TV", "next", true)
                if (current != null && current?.videoId != videoId) skip()
                0
            } else {
                add(videoId, title, channel, durationSec, "TV", if (priority) "next" else "end", false)
                1
            }
        } catch (e: ApiError) {
            if (e.code == "QUEUE_FULL") 3 else 2
        }
    }

    /** Them nhieu bai (vd ca playlist) vao cuoi hang doi; dung khi day. Tra ve so bai da them. */
    fun addMany(hits: List<SearchHit>, addedBy: String?): Int {
        var n = 0
        for (h in hits) {
            if (h.kind != "video") continue
            try {
                add(h.videoId, h.title, h.channel, h.durationSec, addedBy, "end", false)
                n++
            } catch (e: ApiError) {
                if (e.code == "QUEUE_FULL") break
            }
        }
        return n
    }

    /** Thay toan bo hang doi bang [hits] va phat ngay bai dau. Tra ve so bai da dua vao hang doi/phat. */
    /** Che do ngau nhien (nut xuc xac): phat lan luot cac bai, KHONG dua vao hang doi; het thi tu xin them qua [supplier]. */
    @Volatile var randomMode = false
    private var randomSupplier: (suspend () -> List<SearchHit>)? = null

    fun startRandom(hits: List<SearchHit>, supplier: suspend () -> List<SearchHit>): Int {
        val vids = hits.filter { it.kind == "video" }.distinctBy { it.videoId }
        if (vids.isEmpty()) return 0
        queue.clear()
        queueVersion++
        seedPool.clear()
        seedPool.addAll(vids.map { QueueItem(videoId = it.videoId, title = it.title, channel = it.channel, durationSec = it.durationSec, source = "SEED") })
        randomMode = true
        randomSupplier = supplier
        userPaused = false
        halted = false
        startNext()
        return vids.size
    }

    private fun leaveRandom() {
        if (!randomMode) return
        randomMode = false
        randomSupplier = null
        seedPool.clear()
    }

    fun replaceAndPlay(hits: List<SearchHit>, addedBy: String?): Int {
        leaveRandom()
        val vids = hits.filter { it.kind == "video" }.distinctBy { it.videoId }
        if (vids.isEmpty()) return 0
        queue.clear()
        val before = current?.itemId
        var n = 0
        for (h in vids) {
            try {
                add(h.videoId, h.title, h.channel, h.durationSec, addedBy, "end", true)
                n++
            } catch (e: ApiError) {
                if (e.code == "QUEUE_FULL") break
            }
        }
        // Neu dang co bai phat (add() khong tu khoi dong bai moi) thi nhay sang bai dau cua danh sach
        if (n > 0 && current?.itemId == before) skip()
        return n
    }

    fun noteActor(by: String?) {
        lastActor = by
        lastActorAt = System.currentTimeMillis()
    }

    fun pendingVideoIds(): Set<String> {
        val s = HashSet<String>()
        queue.forEach { s.add(it.videoId) }
        current?.let { if (it.source == "USER") s.add(it.videoId) }
        return s
    }

    fun add(
        videoId: String, title: String?, channel: String?, durationSec: Int,
        addedBy: String?, position: String, force: Boolean
    ): QueueItem {
        leaveRandom()
        if (queue.size >= 200) throw ApiError(409, "QUEUE_FULL", "Queue is full")
        if (!force && queue.any { it.videoId == videoId }) {
            throw ApiError(409, "DUPLICATE_PENDING", "Already in queue")
        }
        val noTitle = title.isNullOrBlank()
        val item = QueueItem(
            videoId = videoId,
            title = if (noTitle) "YouTube · $videoId" else title!!.take(500),
            channel = (channel ?: "").take(200),
            durationSec = durationSec,
            addedBy = addedBy?.take(40)
        )
        if (position == "next") queue.add(0, item) else queue.add(item)
        val wasHalted = halted
        if (wasHalted) {
            halted = false
            consecutiveFails = 0
        }
        bump()
        if (current == null || wasHalted) startNext()
        if (noTitle) {
            scope.launch {
                val m = withContext(Dispatchers.IO) { Resolver.meta(videoId) }
                if (m != null && m.title.isNotEmpty()) {
                    item.title = m.title
                    item.channel = m.channel
                    item.durationSec = m.durationSec
                    bump()
                }
            }
        }
        return item
    }

    fun remove(itemId: String) {
        val cur = current
        if (cur != null && cur.itemId == itemId) {
            skip()
            return
        }
        val i = queue.indexOfFirst { it.itemId == itemId }
        if (i < 0) throw ApiError(404, "ITEM_NOT_FOUND", "Item not found")
        queue.removeAt(i)
        bump()
    }

    /** Xoa het hang doi tiep theo (bai dang phat khong bi anh huong). */
    fun queueSize(): Int = queue.size

    fun clearQueue() {
        if (queue.isEmpty()) return
        queue.clear()
        bump()
    }

    /**
     * Da doi sang profile (tai khoan) khac: bo HET hang doi + bai dang phat cua tai khoan cu, nap hang doi rieng cua tai khoan hien hanh
     * (da duoc Profiles khoi phuc vao kho cai dat). Neu dang phat nhac thi phat tiep bai dau cua hang doi moi.
     */
    fun reloadQueueForProfile() {
        resolveJob?.cancel()
        retryJob?.cancel()
        val wasPlaying = current != null
        queue.clear()
        try {
            val txt = if (settings.restoreQueue) settings.sp.getString("queue", null) else null
            if (txt != null) {
                val arr = JSONArray(txt)
                for (i in 0 until arr.length()) queue.add(QueueItem.fromJson(arr.getJSONObject(i)))
            }
        } catch (e: Exception) {
            queue.clear()
        }
        current?.status = "DONE"
        current = null
        state = PState.IDLE
        usingIframe = false
        halted = false
        consecutiveFails = 0
        try { player.stop() } catch (e: Exception) { }
        try { iframeHost?.stop() } catch (e: Exception) { }
        persistLocked = false
        if (queue.isNotEmpty() && wasPlaying) startNext() else bump()
    }

    fun prioritize(itemId: String) {
        val i = queue.indexOfFirst { it.itemId == itemId }
        if (i < 0) throw ApiError(404, "ITEM_NOT_FOUND", "Item not found")
        val it = queue.removeAt(i)
        queue.add(0, it)
        bump()
    }

    fun reorder(itemId: String, newIndex: Int) {
        val i = queue.indexOfFirst { it.itemId == itemId }
        if (i < 0) throw ApiError(404, "ITEM_NOT_FOUND", "Item not found")
        val it = queue.removeAt(i)
        queue.add(newIndex.coerceIn(0, queue.size), it)
        bump()
    }

    fun playNow(itemId: String) {
        val i = queue.indexOfFirst { it.itemId == itemId }
        if (i < 0) throw ApiError(404, "ITEM_NOT_FOUND", "Item not found")
        val item = queue.removeAt(i)
        current?.status = "DONE"
        halted = false
        consecutiveFails = 0
        queueVersion++
        persist()
        playItem(item)
    }

    fun skip() {
        halted = false
        consecutiveFails = 0
        startNext()
    }

    fun pause() {
        userPaused = true
        autoPaused = false
        applyPause()
    }

    fun resume() {
        userPaused = false
        autoPaused = false
        applyResume()
    }

    fun restart() {
        if (usingIframe) iframeHost?.seek(0) else player.seekTo(0)
    }

    /** Doi chat luong video toi da (360/480/720/1080). Ap dung ngay cho bai dang phat: tai lai tu vi tri hien tai. */
    fun setMaxHeight(h: Int) {
        val v = when {
            h <= 360 -> 360
            h <= 480 -> 480
            h <= 720 -> 720
            else -> 1080
        }
        if (v == settings.maxHeight) return
        settings.maxHeight = v
        prefetchedId = null
        val cur = current
        if (cur != null && !usingIframe && (state == PState.PLAYING || state == PState.PAUSED)) {
            playItem(cur, player.currentPosition)
        } else if (cur != null && !usingIframe && state == PState.RESOLVING) {
            playItem(cur, 0L)
        } else {
            publish()
        }
        prefetchHead()
    }

    /** Doi trinh phat (AUTO/EXOPLAYER/IFRAME) trong Cai dat: ap dung ngay, phat tiep bai dang phat tu vi tri hien tai. */
    fun applyBackendChange() {
        prefetchedId = null
        forceIframeItem = null
        fallbackHint = false
        exoFailStreak = 0
        val cur = current
        if (cur != null && (state == PState.PLAYING || state == PState.PAUSED || state == PState.RESOLVING)) {
            val pos = if (state == PState.RESOLVING) 0L else if (usingIframe) iframePos else player.currentPosition
            playItem(cur, pos)
        } else {
            publish()
        }
        prefetchHead()
    }

    /** Bat/tat phu de trong Cai dat: ap dung ngay cho ca ExoPlayer lan IFRAME. */
    fun applySubsChange() {
        val off = settings.subsOff
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, off)
            .setPreferredTextLanguage(null)
            .build()
        iframeHost?.setSubs(off)
    }

    /** Bai se phat tiep theo (dau hang doi, hoac bai goi y tu dong neu hang doi trong) - dung cho dai chu chay. */
    fun peekNextItem(): QueueItem? =
        queue.firstOrNull() ?: if (settings.seedAutoplay || randomMode) seedPool.firstOrNull() else null

    /** Bat/tat "tu phat bai goi y": ap dung ngay. */
    fun applySeedChange() {
        if (!settings.seedAutoplay) {
            seedPool.clear()
        } else if (state == PState.IDLE && queue.isEmpty() && !halted) {
            startNext()
        }
        publish()
    }

    /** Neu he thong co am luong co dinh (mot so TV box HDMI) thi chinh am luong trong app; con lai de player 100% va dung am luong he thong. */
    private fun applyPlayerVolume() {
        val fixed = useSoft()
        player.volume = if (fixed) volume / 100f else 1f
        iframeHost?.setVolume(if (fixed) volume else 100)
    }

    private fun setStreamUnits(units: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, units.coerceIn(0, sysMax()), 0)
        } catch (e: Exception) {
        }
        volume = sysPercent()
        applyPlayerVolume()
    }

    /** Doi am luong he thong; neu sau ~300ms he thong van khong doi (TV/box bo qua lenh) thi chuyen sang am luong trong app. */
    private fun trySystemVolume(targetUnits: Int, intendedPct: Int) {
        val before = sysUnits()
        val t = targetUnits.coerceIn(0, sysMax())
        setStreamUnits(t)
        if (t != before) {
            handler.postDelayed({
                if (!soft && !sysFixed() && sysUnits() == before) {
                    soft = true
                    volume = intendedPct.coerceIn(0, 100)
                    applyPlayerVolume()
                    publish()
                    emitVolume()
                }
            }, 300)
        }
    }

    fun setVolumeAbs(level: Int): Int {
        val v = level.coerceIn(0, 100)
        if (useSoft()) {
            volume = v
            applyPlayerVolume()
        } else {
            trySystemVolume((v * sysMax() / 100f).roundToInt(), v)
        }
        publish()
        emitVolume()
        return volume
    }

    fun changeVolume(delta: Int): Int {
        if (useSoft() || delta == 0) return setVolumeAbs(volume + delta)
        val max = sysMax()
        val step = (abs(delta) * max / 100f).roundToInt().coerceAtLeast(1)
        val target = (sysUnits() + if (delta > 0) step else -step).coerceIn(0, max)
        trySystemVolume(target, (volume + delta).coerceIn(0, 100))
        publish()
        emitVolume()
        return volume
    }

    /** Am luong he thong vua doi (phim VOL tren remote TV/box...) -> app, thanh am luong TV va remote dien thoai doi theo. */
    fun onSystemVolumeChanged() {
        if (useSoft()) return
        val p = sysPercent()
        if (p == volume) return
        volume = p
        applyPlayerVolume()
        publish()
        emitVolume()
    }

    /** Tua: positionMs = vi tri tuyet doi, hoac deltaMs = tua tuong doi (am = lui). */
    fun seekTo(positionMs: Long?, deltaMs: Long) {
        if (current == null || (state != PState.PLAYING && state != PState.PAUSED)) return
        val pos = if (usingIframe) iframePos else player.currentPosition
        var dur = if (usingIframe) iframeDur else player.duration
        if (dur == C.TIME_UNSET || dur <= 0) dur = (current?.durationSec ?: 0) * 1000L
        var target = (positionMs ?: (pos + deltaMs)).coerceAtLeast(0L)
        if (dur > 0) target = target.coerceAtMost(maxOf(0L, dur - 1500L))
        if (usingIframe) iframeHost?.seek(target) else player.seekTo(target)
        lastPosChangeAt = System.currentTimeMillis()
    }

    // TV lifecycle ------------------------------------------------------

    /**
     * Phat lai chac chan sau khi tim bang giong noi (man hinh nhan dang giong noi lam TV roi foreground
     * nen co the bi pause/autoPause hoac player dung ma state van la PLAYING).
     */
    fun forceResume() {
        userPaused = false
        autoPaused = false
        when (state) {
            PState.PAUSED -> applyResume()
            PState.PLAYING -> if (!usingIframe) {
                if (!player.playWhenReady || (player.playbackState == Player.STATE_READY && !player.isPlaying)) player.play()
            } else iframeHost?.resume()
            else -> {}
        }
    }

    fun tvBackground() {
        if (state == PState.PLAYING) {
            autoPaused = true
            applyPause()
        }
    }

    fun tvForeground() {
        if (autoPaused && !userPaused) {
            autoPaused = false
            applyResume()
        }
    }

    fun attachIframeHost(h: IframeHost?) {
        iframeHost = h
        h?.setSubs(settings.subsOff)
        val cur = current
        if (h != null && usingIframe && cur != null && state == PState.RESOLVING) {
            if (watchItem == cur.itemId) h.loadWatch(cur.videoId, cur.itemId, 0) else h.load(cur.videoId, cur.itemId, 0)
            h.setVolume(if (useSoft()) volume else 100)
        }
    }

    // ------------------------------------------------------------------ internals

    private fun applyPause() {
        if (state == PState.PLAYING) {
            if (usingIframe) iframeHost?.pause() else player.pause()
            state = PState.PAUSED
            publish()
        } else if (state == PState.RESOLVING) {
            publish() // remembered through userPaused / autoPaused flags
        }
    }

    private fun applyResume() {
        if (state == PState.PAUSED) {
            if (usingIframe) iframeHost?.resume() else player.play()
            state = PState.PLAYING
            publish()
        }
    }

    private fun bump() {
        queueVersion++
        persist()
        publish()
        prefetchHead()
    }

    /** Lay san link bai ke tiep ngay khi no len dau hang doi, de bam chuyen bai la phat lien. */
    private val prefetchedIds = HashSet<String>()

    private fun prefetchHead() {
        if (settings.backend == "IFRAME") return
        // giai ma san 2 bai ke tiep: bam chuyen bai / het bai la phat gan nhu ngay
        val cand = if (queue.isNotEmpty()) queue.take(2) else if (randomMode || settings.seedAutoplay) seedPool.take(1) else emptyList()
        for (next in cand) {
            val id = next.videoId
            if (id.startsWith("local:") || !prefetchedIds.add(id)) continue
            prefetchedId = id
            if (prefetchedIds.size > 40) prefetchedIds.clear()
            scope.launch(Dispatchers.IO) {
                try {
                    Resolver.resolve(id, settings.maxHeight)
                } catch (e: Exception) {
                    prefetchedIds.remove(id)
                    if (prefetchedId == id) prefetchedId = null
                }
            }
        }
    }

    private fun publish() {
        seq++
        val next = queue.firstOrNull()
        val label = next?.let { it.title + (if (it.addedBy != null) " · ${it.addedBy}" else "") }
        val msg = when {
            netWait -> "net"
            endNetWarn -> "endnet"
            else -> null
        }
        ui.value = UiState(seq, state, current?.title, label, usingIframe, current == null, msg)
    }

    private fun emitError(code: String, msg: String) {
        errorSeq++
        errCode = code
        errMsg = msg
    }

    private fun isOnline(): Boolean {
        val n = connectivity.activeNetwork ?: return false
        val c = connectivity.getNetworkCapabilities(n) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun startNext() {
        resolveJob?.cancel()
        retryJob?.cancel()
        current?.status = "DONE"
        val next = if (queue.isNotEmpty()) queue.removeAt(0) else seedNext()
        if (next == null) {
            current = null
            state = PState.IDLE
            usingIframe = false
            player.stop()
            iframeHost?.stop()
            bump()
            return
        }
        queueVersion++
        persist()
        playItem(next)
        prefetchHead()
    }

    private fun seedNext(): QueueItem? {
        if (!settings.seedAutoplay && !randomMode) return null
        if (seedPool.isEmpty()) {
            fillSeed()
            return null
        }
        val it = seedPool.removeAt(0)
        lastSeedId = it.videoId
        return it
    }

    private fun fillSeed() {
        if (seedFilling) return
        seedFilling = true
        scope.launch {
            var got: List<QueueItem> = emptyList()
            try {
                val sup = randomSupplier
                got = if (randomMode && sup != null) {
                    withContext(Dispatchers.IO) { sup() }.map { QueueItem(videoId = it.videoId, title = it.title, channel = it.channel, durationSec = it.durationSec, source = "SEED") }
                } else withContext(Dispatchers.IO) { loadSeed() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
            }
            seedFilling = false
            if (got.isNotEmpty()) {
                seedPool.addAll(got)
                if (current == null && queue.isEmpty()) startNext()
            } else {
                delay(10_000)
                if (current == null && queue.isEmpty()) startNext()
            }
        }
    }

    private fun loadSeed(): List<QueueItem> {
        val out = ArrayList<QueueItem>()
        val txt = app.assets.open("seed.json").bufferedReader().use { it.readText() }
        val root = JSONObject(txt)
        val vids = root.optJSONArray("videos")
        if (vids != null) {
            for (i in 0 until vids.length()) {
                val o = vids.getJSONObject(i)
                val id = o.optString("videoId")
                if (Util.ID_RE.matches(id)) {
                    out.add(QueueItem(videoId = id, title = o.optString("title", "YouTube · $id"), source = "SEED"))
                }
            }
        }
        val qs = root.optJSONArray("queries")
        if (qs != null) {
            val list = ArrayList<String>()
            for (i in 0 until qs.length()) list.add(qs.getString(i))
            list.shuffle()
            for (q in list.take(2)) {
                try {
                    val (hits, _) = SearchService.search(q, 0, false)
                    for (h in hits) {
                        if (h.durationSec in 120..900 && h.videoId != lastSeedId) {
                            out.add(
                                QueueItem(
                                    videoId = h.videoId, title = h.title, channel = h.channel,
                                    durationSec = h.durationSec, source = "SEED"
                                )
                            )
                        }
                    }
                } catch (e: Throwable) {
                }
            }
        }
        out.shuffle()
        return out
    }

    private fun playItem(item: QueueItem, startPos: Long = 0L) {
        resolveJob?.cancel()
        retryJob?.cancel()
        current = item
        item.status = "RESOLVING"
        state = PState.RESOLVING
        netWait = false
        sources = emptyList()
        srcIdx = 0
        if (lastItemId != item.itemId) {
            if (tone != 0) { tone = 0; applyTone() }   // bai moi: ve tone goc
            lastItemId = item.itemId
            reresolved = false
            stallRetries = 0
            resumeRetries = 0
            resumeBasePos = 0L
        }
        lastPos = -1
        publish()

        val useIframe = settings.backend == "IFRAME" ||
            (settings.backend == "AUTO" && forceIframeItem == item.itemId)
        if (useIframe || watchItem == item.itemId) {
            playIframe(item, startPos)
            return
        }
        usingIframe = false
        iframeHost?.stop()
        resolveJob = scope.launch {
            try {
                val r = resolve(item)
                sources = r.sources
                curStage = r.stage
                srcIdx = 0
                if (item.title.startsWith("YouTube · ") && r.title.isNotEmpty()) {
                    item.title = r.title
                    item.channel = r.channel
                    item.durationSec = r.durationSec
                }
                startExo(item, startPos)
            } catch (e: UnavailableException) {
                lastFailInfo = e
                if (!isOnline() || !nextFallback(item, startPos)) failCurrent(item, "UNAVAILABLE")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailInfo = e
                if (!isOnline()) waitNetwork(item, startPos) else if (!nextFallback(item, startPos)) failCurrent(item, "PLAYBACK_FAILED")
            }
        }
    }

    private suspend fun resolve(item: QueueItem): Resolved {
        Resolver.cached(item.videoId, settings.maxHeight)?.let { return it }
        if (Resolver.isInflight(item.videoId)) {
            withContext(Dispatchers.IO) { Resolver.waitInflight(item.videoId, 8000) }
            Resolver.cached(item.videoId, settings.maxHeight)?.let { return it }
        }
        var attempt = 0
        while (true) {
            try {
                val r = withTimeoutOrNull(45_000) {
                    withContext(Dispatchers.IO) { Resolver.resolve(item.videoId, settings.maxHeight) }
                }
                if (r != null) return r
                throw java.io.IOException("timeout")
            } catch (e: UnavailableException) {
                throw e
            } catch (e: org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException) {
                throw UnavailableException(e.message ?: "unavailable")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                attempt++
                if (attempt >= 3) throw e
                delay(1000L shl (attempt - 1))
            }
        }
    }

    private fun startExo(item: QueueItem, startPos: Long) {
        if (current?.itemId != item.itemId) return
        val s = sources.getOrNull(srcIdx) ?: run {
            failCurrent(item, "PLAYBACK_FAILED")
            return
        }
        val dsfFor: (String) -> DataSource.Factory = { ua ->
            DefaultHttpDataSource.Factory()
                .setUserAgent(s.ua ?: ua)
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(10_000)
                .setAllowCrossProtocolRedirects(true)
        }
        // Tai theo tung doan 4 MB (range=) de YouTube khong bop toc do -> het dung ~10 giay sau vai giay dau
        // Bai da tai ve (file://...) doc thang tu bo nho may, khong qua mang
        val pf = if (s.video.startsWith("file:") || s.video.startsWith("content:")) ProgressiveMediaSource.Factory(DefaultDataSource.Factory(app))
        else ProgressiveMediaSource.Factory(YtChunkedDataSource.wrap(dsfFor))
        val src = if (TvFallback.isHls(s.video)) {
            HlsMediaSource.Factory(dsfFor(TvFallback.UA)).createMediaSource(MediaItem.fromUri(s.video))
        } else if (s.audio != null) {
            MergingMediaSource(
                pf.createMediaSource(MediaItem.fromUri(s.video)),
                pf.createMediaSource(MediaItem.fromUri(s.audio))
            )
        } else {
            pf.createMediaSource(MediaItem.fromUri(s.video))
        }
        usingIframe = false
        applyPlayerVolume()
        player.setMediaSource(src, startPos)
        player.prepare()
        player.playWhenReady = !(userPaused || autoPaused)
    }

    private fun onStarted() {
        val item = current ?: return
        item.status = "PLAYING"
        state = if (userPaused || autoPaused) PState.PAUSED else PState.PLAYING
        consecutiveFails = 0
        exoFailStreak = 0
        failScreenShown = false
        lastPosChangeAt = System.currentTimeMillis()
        publish()
    }

    /**
     * Dang phat giua chung ma loi/dung/bi cat: lay lai link va PHAT TIEP tu vi tri hien tai thay vi nhay sang bai khac.
     * Moi lan phat duoc >90 giay thi duoc tinh lai so lan thu, nen video dai nhieu gio van phat het.
     */
    private fun tryResume(item: QueueItem, pos: Long): Boolean {
        if (pos - resumeBasePos > 90_000) resumeRetries = 0
        if (resumeRetries >= 8) return false
        resumeRetries++
        resumeBasePos = pos
        Resolver.invalidate(item.videoId)
        playItem(item, pos)
        return true
    }

    private fun trackEnded() {
        consecutiveFails = 0
        val cur = current
        if (cur != null) {
            // Bao "het video" nhung chua toi cuoi (mang cat ngang...) -> phat tiep, khong chuyen bai
            val pos = if (usingIframe) iframePos else player.currentPosition
            val expected = when {
                cur.videoId.startsWith("local:") -> if (usingIframe) 0L else player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                cur.durationSec > 0 -> cur.durationSec * 1000L
                usingIframe -> iframeDur
                else -> player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            }
            if (expected > 0 && expected != Long.MAX_VALUE && pos > 0 && pos < expected - 10_000 && tryResume(cur, pos)) return
        }
        if (cur != null) {
            when (repeatMode.value) {
                1 -> {
                    // Lap 1 bai: phat lai chinh bai nay tu dau
                    userPaused = false
                    autoPaused = false
                    playItem(cur)
                    return
                }
                2 -> {
                    // Lap hang doi: dua ban sao cua bai vua phat xong ve cuoi hang doi
                    queue.add(
                        QueueItem(
                            videoId = cur.videoId, title = cur.title, channel = cur.channel,
                            durationSec = cur.durationSec, addedBy = cur.addedBy, source = cur.source
                        )
                    )
                    queueVersion++
                    persist()
                }
            }
        }
        startNext()
    }

    private fun handleExoError(e: PlaybackException) {
        lastFailInfo = e
        val item = current ?: return
        if (usingIframe) return
        val pos = player.currentPosition
        val net = e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        if (net && !isOnline()) {
            player.stop()
            waitNetwork(item, pos)
            return
        }
        val isYt = Util.parseVideoId(item.videoId) == item.videoId
        val resumeAt = if (pos > 5000) pos else 0L
        // 403 ngay luc dau = link cua client nay bi chan, khong can thu nguon khac cung client
        val forbidden = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode == 403
        if (!forbidden || pos > 60_000) {
            if (srcIdx + 1 < sources.size) {
                srcIdx++
                startExo(item, resumeAt)
                return
            }
            if (pos > 5000 && tryResume(item, pos)) return
        }
        if (isYt && sources.getOrNull(srcIdx)?.video?.startsWith("http") == true) {
            if (curStage + 1 < TvFallback.STAGES) {
                TvFallback.skipTo(item.videoId, curStage + 1)
                Resolver.invalidate(item.videoId)
                playItem(item, resumeAt)
                return
            }
            if (nextFallback(item, resumeAt)) return
        }
        if (!reresolved) {
            reresolved = true
            Resolver.invalidate(item.videoId)
            playItem(item, if (pos > 5000) pos else 0L)
            return
        }
        failCurrent(item, "PLAYBACK_FAILED")
    }

    /**
     * F5 / mang vua tro lai: phat lai bai hien tai tu vi tri dang nghe (bo link cu, xoa trang thai loi).
     * auto = true (mang vua co lai): chi lam khi app dang ket / bao loi; bai dang chay tot thi de yen.
     * auto = false (nguoi dung bam F5): luon tai lai bai dang phat.
     */
    fun recoverNetwork(auto: Boolean) {
        scope.launch {
            val item = current ?: return@launch
            val st = state
            val stuck = netWait || st == PState.RESOLVING || st == PState.ERROR || st == PState.IDLE
            if (auto && !stuck) return@launch
            val pos = if (usingIframe) iframePos else player.currentPosition
            retryJob?.cancel()
            netWait = false
            consecutiveFails = 0
            exoFailStreak = 0
            failScreenShown = false
            reresolved = false
            srcIdx = 0
            Resolver.invalidate(item.videoId)
            playItem(item, if (pos > 5000) pos else 0L)
        }
    }

    // ---- sap het bai ma van mat mang: bao truoc de nguoi dung biet bai ke tiep se chua phat duoc ----
    private var endNetWarn = false

    private fun checkEndOffline() {
        var want = false
        val it0 = current
        if (it0 != null && state == PState.PLAYING && !netWait && !it0.videoId.startsWith("local:") &&
            sources.getOrNull(srcIdx)?.video?.let { v -> v.startsWith("file:") || v.startsWith("content:") } != true) {
            val pos = if (usingIframe) iframePos else player.currentPosition
            var dur = if (usingIframe) iframeDur else player.duration
            if (dur == C.TIME_UNSET || dur <= 0) dur = it0.durationSec * 1000L
            val offline = !isOnline() || !vn.savify.karaoke.NetWatch.isUp()
            want = offline && dur > 0 && dur - pos <= 20_000L
        }
        if (want != endNetWarn) {
            endNetWarn = want
            publish()
        }
    }

    private fun waitNetwork(item: QueueItem, pos: Long) {
        netWait = true
        state = PState.RESOLVING
        publish()
        retryJob?.cancel()
        retryJob = scope.launch {
            while (!isOnline()) delay(3000)
            delay(1500)
            if (current?.itemId == item.itemId) playItem(item, pos)
        }
    }

    private fun failCurrent(item: QueueItem, code: String) {
        if (current?.itemId != item.itemId) return
        item.status = "UNAVAILABLE"
        if (code != "UNAVAILABLE" && settings.backend == "AUTO" && !usingIframe) {
            exoFailStreak++
            if (exoFailStreak >= 3 && forceIframeItem != item.itemId) {
                forceIframeItem = item.itemId
                fallbackHint = true
                playItem(item)
                return
            }
        }
        consecutiveFails++
        if (consecutiveFails >= 3 && !failScreenShown) {
            // Nhieu bai lien tiep khong phat duoc (thuong do may khac/ mang): hien bang loi TOAN MAN HINH de chup lai
            failScreenShown = true
            val info = StringBuilder()
            info.append("Khong phat duoc ").append(consecutiveFails).append(" bai lien tiep\n")
            info.append("Ma loi: ").append(code).append(" | Bai: ").append(item.title).append(" (").append(item.videoId).append(")\n")
            info.append("Trinh phat: ").append(settings.backend).append(if (usingIframe) " (iframe)" else " (exoplayer)")
            info.append(" | Mang: ").append(if (isOnline()) "co" else "KHONG").append('\n')
            lastFailInfo?.let { info.append(CrashLog.describe(it)) }
            CrashLog.writeText(app, "PLAYBACK", info.toString())
            CrashLog.showScreen(app)
        }
        emitError(code, item.title)
        player.stop()
        iframeHost?.stop()
        state = PState.ERROR
        if (consecutiveFails >= 5) {
            halted = true
            publish()
            return
        }
        publish()
        scope.launch {
            delay(1500)
            if (current?.itemId == item.itemId && state == PState.ERROR && !halted) startNext()
        }
    }

    // ------------------------------------------------------------------ iframe backend

    private fun playIframe(item: QueueItem, startPos: Long) {
        usingIframe = true
        player.stop()
        state = PState.RESOLVING
        publish()
        val h = iframeHost
        val watch = watchItem == item.itemId
        if (h != null) {
            if (watch) h.loadWatch(item.videoId, item.itemId, (startPos / 1000).toInt())
            else h.load(item.videoId, item.itemId, (startPos / 1000).toInt())
            h.setVolume(if (useSoft()) volume else 100)
        }
        // if no host yet, attachIframeHost() will issue the load
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(if (watch) 60_000L else 25_000L) // never started -> treat as failure (trang xem co the co quang cao)
            if (current?.itemId == item.itemId && state == PState.RESOLVING && usingIframe && !nextFallback(item, startPos)) {
                failCurrent(item, "PLAYBACK_FAILED")
            }
        }
    }

    /** Called from the JS bridge thread. kind: ready | ended | error | pos */
    fun iframeEvent(kind: String, key: String, a: Long, b: Long) {
        handler.post {
            val item = current
            if (item == null || item.itemId != key || !usingIframe) return@post
            when (kind) {
                "ready" -> {
                    if (state == PState.RESOLVING) {
                        retryJob?.cancel()
                        item.status = "PLAYING"
                        consecutiveFails = 0
                        failScreenShown = false
                        state = PState.PLAYING
                        if (userPaused || autoPaused) {
                            iframeHost?.pause()
                            state = PState.PAUSED
                        }
                        publish()
                    }
                }
                "ended" -> trackEnded()
                "error" -> {
                    // 2 invalid id, 5 html5 error, 100 not found, 101/150 embedding disabled
                    if (!nextFallback(item, iframePos.takeIf { state != PState.RESOLVING } ?: 0L)) failCurrent(item, "UNAVAILABLE")
                }
                "pos" -> {
                    iframePos = a
                    iframeDur = b
                }
            }
        }
    }

    // ------------------------------------------------------------------ watchdog / prefetch

    private fun tick() {
        if (usingIframe) return
        val item = current ?: return
        val now = System.currentTimeMillis()
        val pos = player.currentPosition
        val dur = player.duration

        if (state == PState.PLAYING) {
            if (pos != lastPos) {
                lastPos = pos
                lastPosChangeAt = now
            } else if (now - lastPosChangeAt > 15_000 && isOnline()) {
                lastPosChangeAt = now
                if (!tryResume(item, pos)) failCurrent(item, "PLAYBACK_FAILED")
                return
            }
            // prefetch the next item at 70%
            if (dur != C.TIME_UNSET && dur > 0 && pos * 100 / dur >= 70) {
                val next = queue.firstOrNull()
                if (next != null && prefetchedId != next.videoId) {
                    prefetchedId = next.videoId
                    val id = next.videoId
                    scope.launch(Dispatchers.IO) {
                        try {
                            Resolver.resolve(id, settings.maxHeight)
                        } catch (e: Exception) {
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ snapshot / persistence


    // ---- Doi tong (tone): nang/ha cao do bai dang phat theo nua cung, -6..+6; toc do giu nguyen. Chi ExoPlayer (iframe khong ho tro). ----
    @Volatile var tone = 0
        private set

    fun toneSupported(): Boolean = !usingIframe

    /** @return false neu bai dang phat bang trinh phat du phong (iframe) nen khong doi duoc tone. */
    fun setTone(n: Int): Boolean {
        if (usingIframe) return false
        tone = n.coerceIn(-6, 6)
        applyTone()
        publish()
        return true
    }

    private fun applyTone() {
        val pitch = Math.pow(2.0, tone / 12.0).toFloat()
        player.playbackParameters = androidx.media3.common.PlaybackParameters(1f, pitch)
    }

    fun snapshot(): JSONObject {
        val o = JSONObject()
        o.put("version", 1)
        o.put("state", state.name)
        o.put("backend", if (usingIframe) "iframe" else "exoplayer")
        val cur = current
        o.put("nowPlaying", cur?.toJson() ?: JSONObject.NULL)
        val pos: Long
        var dur: Long
        if (usingIframe) {
            pos = iframePos
            dur = iframeDur
        } else {
            pos = if (state == PState.PLAYING || state == PState.PAUSED) player.currentPosition else 0L
            dur = player.duration
            if (dur == C.TIME_UNSET || dur <= 0) dur = (cur?.durationSec ?: 0) * 1000L
        }
        o.put("positionMs", pos)
        o.put("durationMs", dur)
        val arr = JSONArray()
        queue.forEach { arr.put(it.toJson()) }
        o.put("queue", arr)
        o.put("nextUp", queue.firstOrNull()?.toJson() ?: JSONObject.NULL)
        o.put("volume", volume)
        o.put("tone", tone)
        o.put("toneOk", !usingIframe)
        o.put("tvSearch", searchJson())
        o.put("karaoke", karaoke.value)
        o.put("favVer", favVersion)
        o.put("queueVersion", queueVersion)
        o.put("fallbackHint", fallbackHint && usingIframe)
        o.put("netWait", netWait)
        o.put("halted", halted)
        o.put("error", JSONObject().put("seq", errorSeq).put("code", errCode).put("message", errMsg))
        o.put(
            "lastChange",
            JSONObject().put("by", lastActor ?: JSONObject.NULL)
                .put("agoMs", System.currentTimeMillis() - lastActorAt)
        )
        o.put(
            "settings",
            JSONObject().put("backend", settings.backend).put("maxHeight", settings.maxHeight)
                .put("tickerMode", settings.tickerMode).put("seedAutoplay", settings.seedAutoplay)
        )
        return o
    }

    private fun searchJson(): JSONObject {
        val sv = search.value
        val o = JSONObject().put("version", sv.version).put("source", sv.source).put("query", sv.query)
            .put("loading", sv.loading).put("page", sv.page).put("hasMore", sv.hasMore)
            .put("total", sv.results.size)
            .put("title", SearchService.displayQuery(sv.query))
        if (sv.source == "tv" && !sv.loading) {
            val arr = JSONArray()
            val queued = HashSet<String>()
            queue.forEach { queued.add(it.videoId) }
            sv.results.take(1500).forEach { h ->
                arr.put(
                    JSONObject().put("videoId", h.videoId).put("title", h.title).put("channel", h.channel)
                        .put("thumbnailUrl", if (h.thumb.isNotEmpty()) h.thumb else Util.thumb(h.videoId)).put("durationSec", h.durationSec)
                        .put("kind", h.kind).put("count", h.count)
                        .put("alreadyQueued", queued.contains(h.videoId))
                )
            }
            o.put("results", arr)
        }
        return o
    }

    /** Dang doi profile: tam khoa ghi hang doi de hang doi cu khong bi ghi de vao du lieu cua profile moi. */
    @Volatile private var persistLocked = false

    fun lockQueuePersist(on: Boolean) { persistLocked = on }

    private fun persist() {
        if (persistLocked) return
        if (!settings.restoreQueue) return
        try {
            val arr = JSONArray()
            current?.let { if (it.source == "USER") arr.put(it.toJson()) }
            queue.forEach { arr.put(it.toJson()) }
            settings.sp.edit().putString("queue", arr.toString()).apply()
        } catch (e: Exception) {
        }
    }

    private fun restore() {
        if (!settings.restoreQueue) return
        try {
            val txt = settings.sp.getString("queue", null) ?: return
            val arr = JSONArray(txt)
            for (i in 0 until arr.length()) {
                val it = QueueItem.fromJson(arr.getJSONObject(i))
                queue.add(it)
            }
        } catch (e: Exception) {
            queue.clear()
        }
    }
}
