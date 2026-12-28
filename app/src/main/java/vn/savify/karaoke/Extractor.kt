package vn.savify.karaoke

import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Request as OkRequest

/** HTTP client used by NewPipe Extractor. */
class NpDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val url = request.url()
        val data = request.dataToSend()
        val body = if (data != null) data.toRequestBody()
        else if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody()
        else null

        val rb = OkRequest.Builder().method(method, body).url(url)
            .addHeader("User-Agent", Util.UA)
        for ((name, values) in request.headers()) {
            rb.removeHeader(name)
            for (v in values) rb.addHeader(name, v)
        }
        val resp = client.newCall(rb.build()).execute()
        if (resp.code == 429) {
            resp.close()
            throw ReCaptchaException("reCaptcha Challenge requested", url)
        }
        val text = resp.body?.string()
        val finalUrl = resp.request.url.toString()
        return Response(resp.code, resp.message, resp.headers.toMultimap(), text, finalUrl)
    }
}

/** Phuong an du phong khi NewPipe loi: doc trang ket qua YouTube va oEmbed bang OkHttp (khong dung NewPipe/Jsoup). */
object YtScrape {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun get(url: String): String {
        val rq = OkRequest.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
            .header("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.6")
            .header("Cookie", "CONSENT=YES+1; SOCS=CAI")
            .build()
        client.newCall(rq).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP " + r.code)
            return r.body?.string() ?: throw java.io.IOException("empty body")
        }
    }

    private fun parseDur(t: String?): Int {
        if (t == null) return -1
        var total = 0
        for (part in t.split(':')) total = total * 60 + (part.trim().toIntOrNull() ?: return -1)
        return total
    }

    private fun textOf(o: org.json.JSONObject?): String {
        if (o == null) return ""
        val simple = o.optString("simpleText")
        if (simple.isNotEmpty()) return simple
        return o.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
    }

    /** Duyet JSON cua YouTube, gom video + playlist (giong trang tim kiem) va the "tai tiep" (continuation). */
    private fun walk(o: Any?, out: ArrayList<SearchHit>, seen: HashSet<String>, tok: Array<String?>) {
        when (o) {
            is org.json.JSONObject -> {
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.opt(k)
                    if (k == "videoRenderer" && v is org.json.JSONObject) {
                        val id = v.optString("videoId")
                        val dur = parseDur(v.optJSONObject("lengthText")?.optString("simpleText"))
                        if (Util.ID_RE.matches(id) && dur > 60 && seen.add(id)) {
                            out.add(SearchHit(id, textOf(v.optJSONObject("title")), textOf(v.optJSONObject("ownerText")), dur))
                        }
                    } else if (k == "playlistRenderer" && v is org.json.JSONObject) {
                        val id = v.optString("playlistId")
                        if (id.isNotEmpty() && !id.startsWith("RD") && seen.add(id)) {
                            val cnt = v.optString("videoCount").filter { c -> c.isDigit() }.toIntOrNull() ?: 0
                            var th = v.optJSONArray("thumbnails")?.optJSONObject(0)?.optJSONArray("thumbnails")?.let { a ->
                                a.optJSONObject(a.length() - 1)?.optString("url")
                            } ?: ""
                            if (th.startsWith("//")) th = "https:$th"
                            out.add(SearchHit(id, textOf(v.optJSONObject("title")), textOf(v.optJSONObject("shortBylineText")), 0, "playlist", th, cnt))
                        }
                    } else if (k == "lockupViewModel" && v is org.json.JSONObject) {
                        if (v.optString("contentType") == "LOCKUP_CONTENT_TYPE_PLAYLIST") {
                            val id = v.optString("contentId")
                            val title = v.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                                ?.optJSONObject("title")?.optString("content") ?: ""
                            if (id.isNotEmpty() && !id.startsWith("RD") && title.isNotEmpty() && seen.add(id)) {
                                out.add(SearchHit(id, title, "", 0, "playlist", "", 0))
                            }
                        }
                    } else if (k == "continuationItemRenderer" && v is org.json.JSONObject) {
                        val t = v.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")?.optString("token")
                        if (!t.isNullOrEmpty() && tok[0] == null) tok[0] = t
                    } else walk(v, out, seen, tok)
                }
            }
            is org.json.JSONArray -> for (i in 0 until o.length()) walk(o.opt(i), out, seen, tok)
        }
    }

    /** Thu lai toi 3 lan (loi mang thoang qua) truoc khi bao loi; trang chua lay duoc se duoc lay lai o lan sau. */
    private fun <T> retry3(block: () -> T): T {
        var last: Throwable? = null
        for (i in 0 until 3) {
            try { return block() } catch (e: Throwable) {
                last = e
                try { Thread.sleep(600L * (i + 1)) } catch (ie: InterruptedException) { throw e }
            }
        }
        throw last!!
    }

    private class FSess {
        val created = System.currentTimeMillis()
        val seen = HashSet<String>()
        val pages = ArrayList<List<SearchHit>>()
        var started = false
        var done = false
        var next: String? = null
    }

    private val sessions = object : LinkedHashMap<String, FSess>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FSess>?): Boolean = size > 20
    }

    /** Tim bang API noi bo cua YouTube (InnerTube): trang dau (token = null) hoac trang tiep theo (continuation). Khong loc: video + playlist nhu YouTube. */
    private fun innertubePage(q: String, token: String?, seen: HashSet<String>): Pair<List<SearchHit>, String?> {
        val ver = "2.20260105.01.00"
        val body = org.json.JSONObject()
            .put("context", org.json.JSONObject().put("client", org.json.JSONObject()
                .put("clientName", "WEB").put("clientVersion", ver).put("hl", "vi").put("gl", "VN")))
        if (token == null) body.put("query", q) else body.put("continuation", token)
        val rq = OkRequest.Builder().url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
            .header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", ver)
            .header("Cookie", "CONSENT=YES+1; SOCS=CAI")
            .build()
        client.newCall(rq).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP " + r.code)
            val root = org.json.JSONObject(r.body?.string() ?: throw java.io.IOException("empty body"))
            val out = ArrayList<SearchHit>()
            val tok = arrayOfNulls<String>(1)
            walk(root, out, seen, tok)
            return Pair(out, tok[0])
        }
    }

    /** Doc trang ket qua HTML (phuong an cuoi cung, chi co trang dau). */
    private fun htmlSearch(q: String, seen: HashSet<String>): Pair<List<SearchHit>, String?> {
        val url = "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(q, "UTF-8") + "&hl=vi&gl=VN"
        val html = get(url)
        var key = "ytInitialData = "
        var i = html.indexOf(key)
        if (i < 0) {
            key = "ytInitialData\"] = "
            i = html.indexOf(key)
        }
        if (i < 0) throw java.io.IOException("ytInitialData not found")
        val start = i + key.length
        val end = html.indexOf(";</script>", start).takeIf { it > 0 } ?: throw java.io.IOException("bad page")
        val root = org.json.JSONObject(html.substring(start, end))
        val out = ArrayList<SearchHit>()
        val tok = arrayOfNulls<String>(1)
        walk(root, out, seen, tok)
        return Pair(out, tok[0])
    }

    /**
     * Tim kiem phan trang KHONG gioi han (dung lai the continuation cua YouTube). Tra ve (ket qua trang do, con nua khong).
     * Moi trang tra ve luon co it nhat 1 ket qua moi (trang rong sau khi loc/trung duoc gop voi trang ke tiep), nen giao dien khong dung som.
     */
    fun searchPage(q: String, page: Int): Pair<List<SearchHit>, Boolean> {
        val s = synchronized(sessions) {
            var e = sessions[q]
            if (e == null || (page == 0 && System.currentTimeMillis() - e.created > 5 * 60_000)) {
                e = FSess()
                sessions[q] = e
            }
            e
        }
        synchronized(s) {
            while (s.pages.size <= page && !s.done) {
                val acc = ArrayList<SearchHit>()
                var raw = 0
                while (acc.isEmpty() && !s.done && raw++ < 40) {
                    val r: Pair<List<SearchHit>, String?>
                    if (!s.started) {
                        val first: Pair<List<SearchHit>, String?>? = try {
                            innertubePage(q, null, s.seen)
                        } catch (e: Throwable) {
                            null
                        }
                        r = if (first != null && first.first.isNotEmpty()) first else htmlSearch(q, s.seen)
                        s.started = true
                    } else {
                        r = retry3 { innertubePage(q, s.next, s.seen) }
                    }
                    acc.addAll(r.first)
                    s.next = r.second
                    if (r.second == null) s.done = true
                }
                s.pages.add(acc)
            }
            val list = s.pages.getOrNull(page) ?: emptyList()
            return Pair(list, s.pages.size > page + 1 || !s.done)
        }
    }

    /** Tieu de + kenh qua oEmbed (nhe, on dinh). */
    fun oembed(id: String): Pair<String, String>? = try {
        val j = org.json.JSONObject(get("https://www.youtube.com/oembed?format=json&url=" +
            java.net.URLEncoder.encode("https://www.youtube.com/watch?v=$id", "UTF-8")))
        Pair(j.optString("title"), j.optString("author_name"))
    } catch (e: Throwable) {
        null
    }
}

/** Bien LinkageError/NoSuchMethodError (thu vien khong hop Android cu) thanh Exception thuong de app khong sap, loi duoc ghi lai. */
inline fun <T> guard(block: () -> T): T {
    try {
        return block()
    } catch (e: LinkageError) {
        CrashLog.soft("LINKAGE", e)
        throw java.io.IOException("LinkageError: " + e.javaClass.simpleName + ": " + e.message, e)
    }
}

object Np {
    private var done = false

    @Synchronized
    fun init(lang: String = "vi", country: String = "VN") {
        if (done) return
        NewPipe.init(NpDownloader(), Localization(lang, country), ContentCountry(country))
        done = true
    }
}

class UnavailableException(msg: String) : Exception(msg)

/** One way to play a video: a single progressive URL, or video-only + audio-only to merge. */
data class Src(val video: String, val audio: String?, val ua: String? = null)

data class Resolved(
    val sources: List<Src>,
    val expiresAt: Long,
    val title: String,
    val channel: String,
    val durationSec: Int,
    val stage: Int = 0
)

object Resolver {
    private val cache = ConcurrentHashMap<String, Resolved>()
    private val expireRe = Regex("[?&]expire=(\\d+)")

    fun cached(id: String, maxH: Int): Resolved? {
        val key = "$id|$maxH"
        val r = cache[key] ?: return null
        if (System.currentTimeMillis() > r.expiresAt - 60_000) {
            cache.remove(key)
            return null
        }
        return r
    }

    private val inflight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Giai ma san luong khi nguoi dung dang tro vao video (nen bam OK la phat ngay, khong cho 2-3 giay). */
    fun prefetch(id: String, maxH: Int) {
        if (id.isEmpty() || id.startsWith("local:") || cached(id, maxH) != null) return
        if (!inflight.add(id)) return
        Thread {
            try { resolve(id, maxH) } catch (e: Throwable) { } finally { inflight.remove(id) }
        }.also { it.isDaemon = true }.start()
    }

    fun isInflight(id: String): Boolean = inflight.contains(id)

    /** Dang giai ma san (do tro vao video) thi doi no xong thay vi giai ma lai tu dau. Goi tu luong IO. */
    fun waitInflight(id: String, maxMs: Long) {
        var w = 0L
        while (inflight.contains(id) && w < maxMs) { Thread.sleep(40); w += 40 }
    }

    /** Doi tai khoan: bo het link da nho. */
    fun clearAll() {
        cache.clear()
        TvFallback.reset()
    }

    fun invalidate(id: String) {
        cache.keys.removeAll { it.startsWith("$id|") }
    }

    private fun heightOf(s: VideoStream): Int =
        Regex("\\d+").find(s.resolution ?: "")?.value?.toIntOrNull() ?: 0

    /** Blocking. Call from a background thread. */
    fun resolve(videoId: String, maxH: Int): Resolved = guard { resolveImpl(videoId, maxH) }

    private fun resolveImpl(videoId: String, maxH: Int): Resolved {
        if (videoId.startsWith("local:")) {
            val u = LocalLib.uriFor(videoId) ?: throw UnavailableException("Local file missing")
            return Resolved(listOf(Src(u, null)), Long.MAX_VALUE, LocalLib.titleFor(videoId), "", 0)
        }
        cached(videoId, maxH)?.let { return it }
        // Bai da tai ve may: phat thang tu file, khong can mang
        Downloads.localUri(videoId)?.let { u ->
            return Resolved(listOf(Src(u, null)), Long.MAX_VALUE, Downloads.metaTitle(videoId), "", 0)
        }
        // Thu lan luot: NewPipe, roi tung client. Buoc da phat loi (403...) thi bo qua.
        var first: Exception? = null
        val deadline = System.currentTimeMillis() + 35_000
        for (stage in TvFallback.firstStage(videoId) until TvFallback.STAGES) {
            try {
                val r = if (stage == 0) resolveNewPipe(videoId, maxH) else TvFallback.resolve(videoId, maxH, stage)
                cache["$videoId|$maxH"] = r
                return r
            } catch (e: Exception) {
                if (first == null) first = e
                CrashLog.soft("PLAY-STAGE-$stage", e)
                if (e is java.net.UnknownHostException || System.currentTimeMillis() > deadline) break
            }
        }
        // Da thu het cac buoc (khong phai dut mang / qua gio): bao "khong co link" de chuyen ngay sang IFrame / trang xem
        val err = first
        if (err != null && (err is java.net.UnknownHostException || System.currentTimeMillis() > deadline)) throw err
        throw UnavailableException(err?.message ?: "No playable stream")
    }

    private fun resolveNewPipe(videoId: String, maxH: Int): Resolved {
        val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
        val prog = DeliveryMethod.PROGRESSIVE_HTTP

        val allMuxed = info.videoStreams.filter { it.deliveryMethod == prog && !it.content.isNullOrEmpty() }
        val allVideoOnly = info.videoOnlyStreams.filter {
            it.deliveryMethod == prog && it.format == MediaFormat.MPEG_4 && !it.content.isNullOrEmpty()
        }
        val allAudios = info.audioStreams.filter { it.deliveryMethod == prog && !it.content.isNullOrEmpty() }

        // Link tu client ANDROID/IOS it bi YouTube chan (403) hon link WEB -> thu truoc.
        // Video va audio phai cung 1 client (cung chu ky/UA) nen chia nhom theo client.
        val out = ArrayList<Src>()
        for (rank in 0..2) {
            val muxed = allMuxed.filter { YtChunkedDataSource.clientRank(it.content) == rank }
            val videoOnly = allVideoOnly.filter { YtChunkedDataSource.clientRank(it.content) == rank }
            val audios = allAudios.filter { YtChunkedDataSource.clientRank(it.content) == rank }
            val audio = audios.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
                ?: audios.maxByOrNull { it.averageBitrate }

            val bestMuxed = muxed.filter { heightOf(it) <= maxH }.maxByOrNull { heightOf(it) }
                ?: muxed.minByOrNull { heightOf(it) }
            val bestVideo = videoOnly.filter { heightOf(it) <= maxH }.maxByOrNull { heightOf(it) }

            if (bestVideo != null && audio != null &&
                (bestMuxed == null || heightOf(bestVideo) > heightOf(bestMuxed))
            ) {
                out.add(Src(bestVideo.content, audio.content))
            }
            if (bestMuxed != null) out.add(Src(bestMuxed.content, null))
        }
        if (out.isEmpty()) throw UnavailableException("No playable stream")

        val exp = expireRe.find(out[0].video)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
            ?: (System.currentTimeMillis() + 5 * 60_000)
        val r = Resolved(out, exp, info.name ?: "", info.uploaderName ?: "", info.duration.toInt())
        return r
    }

    /** Link kenh cua video (de mo kenh tren dien thoai). */
    fun channelUrl(videoId: String): String? = try {
        StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId").uploaderUrl?.takeIf { it.isNotEmpty() }
    } catch (e: Throwable) {
        null
    }

    /** Title/channel/duration only (used by "paste link"). Returns null on failure. */
    fun meta(videoId: String): Resolved? = try {
        val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
        Resolved(emptyList(), 0, info.name ?: "", info.uploaderName ?: "", info.duration.toInt())
    } catch (e: Throwable) {
        YtScrape.oembed(videoId)?.let { Resolved(emptyList(), 0, it.first, it.second, 0) }
    }
}

/** kind = "video" | "playlist". Voi playlist: videoId = ma playlist, count = so video (0 = chua biet), thumb = anh bia. */
data class SearchHit(
    val videoId: String, val title: String, val channel: String, val durationSec: Int,
    val kind: String = "video", val thumb: String = "", val count: Int = 0
)

object SearchService {
    private class Sess(val ex: ListExtractor<out InfoItem>) {
        val created = System.currentTimeMillis()
        var started = false
        var done = false
        var next: Page? = null
        val seen = HashSet<String>()
        val pages = ArrayList<List<SearchHit>>()
    }

    private val cache = object : LinkedHashMap<String, Sess>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Sess>?): Boolean = size > 30
    }

    private val PL_ID = Regex("^[A-Za-z0-9_-]{2,64}$")
    private val UC_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val titles = ConcurrentHashMap<String, String>()

    /** Tu khoa dang mo playlist co dang "pl:<ma>" - hien ten playlist thay vi ma. */
    fun displayQuery(q: String): String = when {
        q.startsWith("pl:") -> titles[q.substring(3)]?.takeIf { it.isNotEmpty() } ?: "Danh sách phát"
        q.startsWith("rel:") -> "Bài giống: " + (titles[q]?.takeIf { it.isNotEmpty() } ?: "…")
        q.startsWith("ch:") || q.startsWith("uc:") -> "Kênh: " + (titles[q]?.takeIf { it.isNotEmpty() } ?: "…")
        else -> q
    }

    /** Tu khoa dang \"pl:\" (xem trong playlist) hoac \"ch:\" (xem video cua kenh). */
    fun isSubQuery(q: String): Boolean = q.startsWith("pl:") || q.startsWith("ch:") || q.startsWith("uc:") || q.startsWith("rel:")

    private fun newExtractor(q: String): ListExtractor<out InfoItem> {
        val svc = ServiceList.YouTube
        if (q.startsWith("pl:")) {
            val id = q.substring(3)
            if (!PL_ID.matches(id)) throw IllegalArgumentException("bad playlist id")
            return svc.getPlaylistExtractor("https://www.youtube.com/playlist?list=$id")
        }
        if (q.startsWith("ch:")) {
            // "ch:<ma video>": lay kenh cua video do roi tai toan bo video cua kenh (tab Video), khong phai tim theo ten kenh
            val vid = q.substring(3)
            if (!PL_ID.matches(vid)) throw IllegalArgumentException("bad video id")
            val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$vid")
            val chUrl = info.uploaderUrl?.takeIf { it.isNotEmpty() } ?: throw IllegalStateException("không có kênh")
            val ch = svc.getChannelExtractor(chUrl)
            ch.fetchPage()
            titles[q] = try { ch.name ?: info.uploaderName ?: "" } catch (e: Throwable) { info.uploaderName ?: "" }
            val tab = ch.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
                ?: throw IllegalStateException("kênh không có tab Video")
            return svc.getChannelTabExtractor(tab)
        }
        if (q.startsWith("uc:")) {
            // "uc:<ma kenh UC...>": tai video cua kenh theo ma kenh (kenh dang ky nhap tu Takeout)
            val cid = q.substring(3)
            if (!UC_ID.matches(cid)) throw IllegalArgumentException("bad channel id")
            val ch = svc.getChannelExtractor("https://www.youtube.com/channel/$cid")
            ch.fetchPage()
            titles[q] = try { ch.name ?: "" } catch (e: Throwable) { "" }
            val tab = ch.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
                ?: throw IllegalStateException("kênh không có tab Video")
            return svc.getChannelTabExtractor(tab)
        }
        // Khong loc loai: giong trang tim kiem YouTube (video, MV, playlist...)
        val handler = svc.searchQHFactory.fromQuery(q, emptyList(), "")
        return svc.getSearchExtractor(handler)
    }

    private fun toHit(it: InfoItem, keepShort: Boolean = false): SearchHit? {
        if (it is PlaylistInfoItem) {
            val url = it.url ?: return null
            val id = Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1) ?: return null
            if (id.startsWith("RD")) return null // "Mix" tu dong, khong co danh sach co dinh
            val th = try { it.thumbnails.firstOrNull()?.url ?: "" } catch (e: Throwable) { "" }
            val cnt = try { it.streamCount.toInt().coerceAtLeast(0) } catch (e: Throwable) { 0 }
            titles[id] = it.name ?: ""
            return SearchHit(id, it.name ?: "", it.uploaderName ?: "", 0, "playlist", th, cnt)
        }
        if (it !is StreamInfoItem) return null
        if (it.streamType != StreamType.VIDEO_STREAM) return null
        val dur = it.duration.toInt()
        if (dur <= 0 || (!keepShort && dur <= 60)) return null // shorts (tru khi dang xem kenh/playlist: tab Video khong co Shorts) / chua biet
        val id = Util.parseVideoId(it.url ?: return null) ?: return null
        return SearchHit(id, it.name ?: "", it.uploaderName ?: "", dur)
    }

    /** Blocking. Returns (hits for that page, hasMore). Khong gioi han so trang: cuon toi dau tai toi do. */
    fun setTitle(key: String, title: String) {
        titles[key] = title
    }

    fun search(query: String, page: Int, karaoke: Boolean): Pair<List<SearchHit>, Boolean> {
        // "rel:<ma video>": cac bai giong bai nay (lien quan), khong co trang tiep theo
        if (query.startsWith("rel:")) return Pair(if (page == 0) related(query.substring(4), 30) else emptyList(), false)
        return try {
            guard { searchImpl(query, page, karaoke) }
        } catch (e: Throwable) {
            if (isSubQuery(query)) throw e
            // NewPipe loi (YouTube doi giao dien, thu vien khong hop may...) -> dung phuong an du phong (cung phan trang)
            CrashLog.soft("SEARCH-NEWPIPE", e)
            var q = query.trim()
            val low = q.lowercase()
            if (karaoke && !low.contains("karaoke") && !low.contains("beat")) q += " karaoke"
            YtScrape.searchPage(q, page)
        }
    }

    /** Tat ca playlist cua 1 kenh (tab Danh sach phat), theo ma kenh UC... hoac 1 ma video cua kenh. Goi tu luong IO; loi thi nem ra. */
    fun channelPlaylists(videoId: String, ucId: String): List<SearchHit> {
        val svc = ServiceList.YouTube
        val chUrl: String = if (UC_ID.matches(ucId)) "https://www.youtube.com/channel/$ucId" else {
            if (!PL_ID.matches(videoId)) throw IllegalArgumentException("thiếu mã kênh")
            val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
            info.uploaderUrl?.takeIf { it.isNotEmpty() } ?: throw IllegalStateException("không có kênh")
        }
        val ch = svc.getChannelExtractor(chUrl)
        ch.fetchPage()
        val tab = ch.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.PLAYLISTS) } ?: return emptyList()
        val ex = svc.getChannelTabExtractor(tab)
        ex.fetchPage()
        val out = ArrayList<SearchHit>()
        var page: ListExtractor.InfoItemsPage<out InfoItem> = ex.initialPage
        var n = 0
        while (true) {
            for (it in page.items) {
                val h = toHit(it) ?: continue
                if (h.kind == "playlist" && out.none { o -> o.videoId == h.videoId }) out.add(h)
            }
            val next = page.nextPage
            if (next == null || ++n >= 1000) break
            page = ex.getPage(next)
        }
        return out
    }

    /** Anh dai dien cua kenh dang dang video [videoId] (doc bang reflection cho hop moi ban NewPipe). Loi -> chuoi rong. Goi tu luong IO. */
    fun channelAvatar(videoId: String): String {
        if (!PL_ID.matches(videoId)) return ""
        return try {
            guard {
                val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
                var url = ""
                try {
                    val l = info.javaClass.getMethod("getUploaderAvatars").invoke(info) as? List<*>
                    val im = l?.lastOrNull() ?: l?.firstOrNull()
                    if (im != null) url = (im.javaClass.getMethod("getUrl").invoke(im) as? String) ?: ""
                } catch (e: Throwable) {
                }
                if (url.isEmpty()) {
                    try { url = (info.javaClass.getMethod("getUploaderAvatarUrl").invoke(info) as? String) ?: "" } catch (e: Throwable) { }
                }
                url
            }
        } catch (e: Throwable) {
            ""
        }
    }

    /** Video lien quan toi 1 video (YouTube goi y ben canh video). Loi -> danh sach rong. Goi tu luong IO. */
    fun related(videoId: String, max: Int): List<SearchHit> {
        if (!PL_ID.matches(videoId)) return emptyList()
        return try {
            guard {
                val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
                // doc bang reflection de khong phu thuoc ten ham giua cac ban NewPipe (getRelatedItems / getRelatedStreams)
                val m = try {
                    info.javaClass.getMethod("getRelatedItems")
                } catch (e: NoSuchMethodException) {
                    info.javaClass.getMethod("getRelatedStreams")
                }
                val items = m.invoke(info) as? List<*> ?: emptyList<Any>()
                val out = ArrayList<SearchHit>()
                for (x in items) {
                    val ii = x as? InfoItem ?: continue
                    val h = toHit(ii) ?: continue
                    if (h.kind == "video" && h.videoId != videoId && !Blocked.isBlocked(h) && out.none { o -> o.videoId == h.videoId }) out.add(h)
                    if (out.size >= max) break
                }
                out
            }
        } catch (e: Throwable) {
            emptyList()
        }
    }

    /**
     * Video dang hot (Thinh hanh) tren YouTube, khong can dang nhap. Thu kenh Thinh hanh cua NewPipe truoc;
     * neu khong dung duoc thi tim \"nhac hot\" de van co goi y. Loi -> danh sach rong. Goi tu luong IO.
     */
    fun trending(max: Int): List<SearchHit> {
        val out = ArrayList<SearchHit>()
        try {
            guard {
                Np.init()
                val ex = ServiceList.YouTube.kioskList.getDefaultKioskExtractor()
                ex.fetchPage()
                for (x in ex.initialPage.items) {
                    val h = toHit(x) ?: continue
                    if (h.kind == "video" && !Blocked.isBlocked(h) && out.none { o -> o.videoId == h.videoId }) out.add(h)
                    if (out.size >= max) break
                }
            }
        } catch (e: Throwable) {
            CrashLog.soft("TRENDING", e)
        }
        if (out.isEmpty()) {
            try {
                for (h in search("nhạc hot nhất hiện nay", 0, false).first) {
                    if (h.kind == "video" && !Blocked.isBlocked(h) && out.none { o -> o.videoId == h.videoId }) out.add(h)
                    if (out.size >= max) break
                }
            } catch (e: Throwable) {
            }
        }
        return out
    }

    /** Ten / anh / so bai cua mot playlist (khi dan link vao Yeu thich). Loi mang -> null. */
    fun playlistMeta(id: String): SearchHit? {
        if (!PL_ID.matches(id)) return null
        return try {
            val ex = ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/playlist?list=$id")
            ex.fetchPage()
            val name = try { ex.name ?: "" } catch (e: Throwable) { "" }
            val th = try { ex.thumbnails.firstOrNull()?.url ?: "" } catch (e: Throwable) { "" }
            val cnt = try { ex.streamCount.toInt().coerceAtLeast(0) } catch (e: Throwable) { 0 }
            SearchHit(id, name, "", 0, "playlist", th, cnt)
        } catch (e: Throwable) {
            null
        }
    }

    /** Lay toi da [max] video cua mot playlist (de them ca danh sach vao hang doi). */
    fun playlistVideos(id: String, max: Int): List<SearchHit> {
        val out = ArrayList<SearchHit>()
        var p = 0
        while (out.size < max && p < 60) {
            val r = search("pl:$id", p, false)
            for (h in r.first) if (h.kind == "video" && out.none { it.videoId == h.videoId }) out.add(h)
            if (!r.second) break
            p++
        }
        return if (out.size > max) ArrayList(out.subList(0, max)) else out
    }

    private fun searchImpl(query: String, page: Int, karaoke: Boolean): Pair<List<SearchHit>, Boolean> {
        var q = query.trim()
        val low = q.lowercase()
        if (!isSubQuery(q) && karaoke && !low.contains("karaoke") && !low.contains("beat")) q += " karaoke"
        val key = q
        val keepShort = isSubQuery(q)
        // Chi lam moi phien khi bat dau tim lai (trang 0). Dang cuon (trang > 0) thi giu phien: het han giua chung se phai tai lai tu dau va lech trang.
        val alive = synchronized(cache) {
            cache[key]?.takeIf { page > 0 || System.currentTimeMillis() - it.created <= 5 * 60_000 }
        }
        // Tao extractor NGOAI khoa chung: voi "ch:"/"uc:" no goi mang (vai giay) - giu khoa se chan moi tim kiem/goi y khac
        val s = alive ?: run {
            val fresh = Sess(newExtractor(q))
            synchronized(cache) {
                val e = cache[key]
                if (e != null && (page > 0 || System.currentTimeMillis() - e.created <= 5 * 60_000)) e else { cache[key] = fresh; fresh }
            }
        }
        synchronized(s) {
            while (s.pages.size <= page && !s.done) {
                // Mot "trang" gui cho giao dien = 1 hay nhieu trang that cua YouTube cho den khi co it nhat 1 video moi
                // (trang bi loc het / trung khong lam dung viec tai tiep).
                val acc = ArrayList<SearchHit>()
                var raw = 0
                while (acc.isEmpty() && !s.done && raw++ < 40) {
                    val p: ListExtractor.InfoItemsPage<out InfoItem> = if (!s.started) {
                        s.ex.fetchPage()
                        s.started = true
                        s.ex.initialPage
                    } else {
                        val tok = s.next!!
                        var got: ListExtractor.InfoItemsPage<out InfoItem>? = null
                        var last: Throwable? = null
                        for (i in 0 until 3) {
                            try { got = s.ex.getPage(tok); break } catch (e: Throwable) {
                                last = e
                                try { Thread.sleep(600L * (i + 1)) } catch (ie: InterruptedException) { throw e }
                            }
                        }
                        got ?: throw last!!
                    }
                    s.next = p.nextPage
                    if (s.next == null) s.done = true
                    for (it in p.items) {
                        val h = toHit(it, keepShort) ?: continue
                        if (s.seen.add(h.videoId)) acc.add(h)
                    }
                }
                s.pages.add(acc)
            }
            val list = s.pages.getOrNull(page) ?: emptyList()
            return Pair(list, s.pages.size > page + 1 || !s.done)
        }
    }
}
