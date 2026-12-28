package vn.savify.karaoke

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Phat du phong bang nhieu client YouTube khi NewPipe khong lay duoc link
 * hoac link lay duoc nhung khong phat duoc (403). Cac ham o day CHAN luong: chi goi tu luong nen.
 */
object TvFallback {
    const val UA = "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1"

    private const val SAFARI = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.5 Safari/605.1.15"
    private const val IOS_UA = "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    private class Client(
        val name: String, val id: String, val version: String, val ua: String,
        val extra: Map<String, Any> = emptyMap()
    )

    private fun apple(model: String, os: String, ver: String) =
        mapOf("deviceMake" to "Apple", "deviceModel" to model, "osName" to os, "osVersion" to ver)

    /** Thu tu thu. Thong so lay theo yt-dlp 2026.12.12; YouTube doi thi cap nhat o day. */
    private val CLIENTS = listOf(
        Client("TVHTML5", "7", "5.20260707", UA,
            mapOf("deviceMake" to "Samsung", "deviceModel" to "UKS9800", "osName" to "Tizen", "osVersion" to "2.4.0")),
        Client("TVHTML5_SIMPLY", "75", "1.0", UA),
        Client("IOS", "5", "21.26.4", IOS_UA, apple("iPhone16,2", "iPhone", "18.3.2.22D82")),
        Client("IOS_PRODUCER", "92", "0.147.945",
            "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            apple("iPhone16,2", "iPhone", "18.3.2.22D82")),
        Client("WEB", "1", "2.20260708.00.00", SAFARI),
        Client("MWEB", "2", "2.20260708.05.00",
            "Mozilla/5.0 (iPad; CPU OS 16_7_10 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"),
        Client("WEB_EMBEDDED_PLAYER", "56", "2.20260708.00.00", SAFARI),
        Client("ANDROID", "3", "21.26.364", "com.google.android.youtube/21.26.364 (Linux; U; Android 11) gzip",
            mapOf("androidSdkVersion" to 30, "osName" to "Android", "osVersion" to "11")),
        Client("VISIONOS", "101", "1.02",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            apple("RealityDevice17,1", "visionOS", "26.5.23O471"))
    )

    /** Buoc 0 = NewPipe, buoc 1..n = tung client o tren. */
    val STAGES = CLIENTS.size + 1

    private class Player(val id: String, val sts: Int, var js: String?, var prepared: String?, val at: Long)
    private var player: Player? = null

    private val skipped = ConcurrentHashMap<String, Pair<Int, Long>>()
    private const val SKIP_MS = 30 * 60_000L
    private const val PLAYER_MS = 6 * 3600_000L
    private const val LINK_MS = 20 * 60_000L

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        Solver.app = ctx.applicationContext
    }

    /** Buoc dau tien con dang thu cho video nay (cac buoc truoc da phat loi trong 30 phut qua). */
    fun firstStage(id: String): Int {
        val e = skipped[id] ?: return 0
        return if (System.currentTimeMillis() - e.second < SKIP_MS) e.first else 0
    }

    fun skipTo(id: String, stage: Int) {
        skipped[id] = Pair(stage, System.currentTimeMillis())
    }

    fun isHls(url: String): Boolean = url.contains(".m3u8") || url.contains("/manifest/hls")

    private fun text(rq: Request): String = http.newCall(rq).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP " + r.code)
        r.body?.string() ?: throw IOException("empty body")
    }

    private fun get(url: String): String = text(Request.Builder().url(url).header("User-Agent", UA).build())

    @Synchronized
    private fun loadPlayer(): Player {
        player?.let { if (System.currentTimeMillis() - it.at < PLAYER_MS) return it }
        val id = Regex("player\\\\?/([0-9a-fA-F]{8})\\\\?/")
            .find(get("https://www.youtube.com/iframe_api"))?.groupValues?.get(1)
            ?: throw IOException("player id not found")
        val js = get("https://www.youtube.com/s/player/$id/tv-player-ias.vflset/tv-player-ias.js")
        val sts = Regex("(?:signatureTimestamp|sts)\\s*:\\s*(\\d{5})").find(js)?.groupValues?.get(1)?.toInt()
            ?: throw IOException("signatureTimestamp not found")
        return Player(id, sts, js, null, System.currentTimeMillis()).also { player = it }
    }

    fun signatureTimestamp(): Int? = try { loadPlayer().sts } catch (e: Exception) { null }

    /** Bo nho "buoc loi" (goi khi doi tai khoan). */
    fun reset() = skipped.clear()

    private fun request(c: Client, videoId: String, sts: Int?, token: String = ""): JSONObject {
        val client = JSONObject().put("clientName", c.name).put("clientVersion", c.version)
            .put("userAgent", c.ua).put("hl", "vi").put("gl", "VN")
        for ((k, v) in c.extra) client.put(k, v)
        val context = JSONObject().put("client", client)
        if (c.name == "WEB_EMBEDDED_PLAYER") context.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
        val body = JSONObject()
            .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true)
            .put("context", context)
        if (sts != null) body.put("playbackContext",
            JSONObject().put("contentPlaybackContext", JSONObject().put("signatureTimestamp", sts)))
        val rq = Request.Builder().url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", c.ua)
            .header("X-YouTube-Client-Name", c.id)
            .header("X-YouTube-Client-Version", c.version)
            .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
            .build()
        return JSONObject(text(rq))
    }

    /** Lay link bang client cua buoc [stage] (1 until STAGES). Loi -> nem ngoai le. */
    fun resolve(videoId: String, maxH: Int, stage: Int): Resolved {
        val c = CLIENTS[stage - 1]
        // Khong tai duoc player thi van thu cac client khong can giai ma (IOS, ANDROID...)
        val p = try { loadPlayer() } catch (e: Exception) { CrashLog.soft("TV-PLAYER", e); null }
        var j = request(c, videoId, p?.sts)
        var status = j.optJSONObject("playabilityStatus")?.optString("status")
        // Video doi dang nhap / gioi han tuoi: hoi lai DUNG MOT lan kem token (chi client TVHTML5)
        if (c.name == "TVHTML5" && status != null && (status == "LOGIN_REQUIRED" || status.startsWith("AGE_"))) {
            val token = GoogleAccount.token()
            if (token.isNotEmpty()) {
                j = request(c, videoId, p?.sts, token)
                status = j.optJSONObject("playabilityStatus")?.optString("status")
            }
        }
        if (status != "OK") throw IOException("${c.name}: $status")
        // YouTube doi khi tra ve video khac (video thong bao loi): khong phat nham
        val details = j.optJSONObject("videoDetails")
        if (details?.optString("videoId") != videoId) throw IOException("${c.name}: wrong video")
        val sd = j.optJSONObject("streamingData") ?: throw IOException("${c.name}: no streamingData")
        val sources = sources(p, sd, maxH).map { it.copy(ua = c.ua) }
        if (sources.isEmpty()) throw IOException("${c.name}: no stream")
        return Resolved(
            sources, System.currentTimeMillis() + LINK_MS, details.optString("title"),
            details.optString("author"), details.optString("lengthSeconds").toIntOrNull() ?: 0, stage
        )
    }

    private fun objects(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    /** Link (co the con ma hoa) cua 1 dinh dang: url, chu ky s, ten tham so sp. */
    private class Raw(val url: String, val s: String?, val sp: String)

    private fun raw(f: JSONObject?): Raw? {
        if (f == null) return null
        val url = f.optString("url")
        if (url.isNotEmpty()) return Raw(url, null, "")
        val q = Uri.parse("https://x/?" + f.optString("signatureCipher"))
        val u = q.getQueryParameter("url") ?: return null
        return Raw(u, q.getQueryParameter("s"), q.getQueryParameter("sp") ?: "signature")
    }

    private val N_QUERY = Regex("[?&]n=([^&]+)")
    private val N_PATH = Regex("/n/([^/]+)")

    private fun nOf(url: String): String? =
        (if (isHls(url)) N_PATH else N_QUERY).find(url)?.groupValues?.get(1)?.let { Uri.decode(it) }

    private fun sources(p: Player?, sd: JSONObject, maxH: Int): List<Src> {
        val hls = sd.optString("hlsManifestUrl")
        val muxedAll = objects(sd.optJSONArray("formats")).filter { it.optString("mimeType").startsWith("video/mp4") }
        val muxed = muxedAll.filter { it.optInt("height") <= maxH }.maxByOrNull { it.optInt("height") }
            ?: muxedAll.minByOrNull { it.optInt("height") }
        val adaptive = objects(sd.optJSONArray("adaptiveFormats"))
        val video = adaptive.filter {
            it.optString("mimeType").let { m -> m.startsWith("video/mp4") && m.contains("avc1") } && it.optInt("height") <= maxH
        }.maxByOrNull { it.optInt("height") * 1_000_000_000L + it.optInt("bitrate") }
        val audios = adaptive.filter {
            it.optString("mimeType").let { m -> m.startsWith("audio/mp4") && m.contains("mp4a") }
        }
        // Video long tieng nhieu ngon ngu: giu tieng goc (mac dinh)
        val defaults = audios.filter { it.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") == true }
        val audio = (if (defaults.isEmpty()) audios else defaults).maxByOrNull { it.optInt("bitrate") }

        val rm = raw(muxed)
        val better = video != null && (muxed == null || video.optInt("height") > muxed.optInt("height"))
        val rv = if (better) raw(video) else null
        val ra = if (better) raw(audio) else null

        val all = listOfNotNull(rm, rv, ra, if (hls.isNotEmpty()) Raw(hls, null, "") else null)
        val ns = all.mapNotNull { nOf(it.url) }.distinct()
        val sigs = all.mapNotNull { it.s }.distinct()
        val (nMap, sigMap) = solve(p, ns, sigs)

        fun fix(r: Raw): String {
            var u = r.url
            nOf(u)?.let { n ->
                val out = Uri.encode(nMap[n] ?: throw IOException("n not solved"))
                val m = (if (isHls(u)) N_PATH else N_QUERY).find(u)!!.groups[1]!!.range
                u = u.replaceRange(m, out)
            }
            if (r.s != null) {
                val sig = sigMap[r.s] ?: throw IOException("signature not solved")
                u += (if (u.contains('?')) "&" else "?") + r.sp + "=" + Uri.encode(sig)
            }
            return u
        }

        val out = ArrayList<Src>()
        if (hls.isNotEmpty()) out.add(Src(fix(Raw(hls, null, "")), null))
        if (rv != null && ra != null) out.add(Src(fix(rv), fix(ra)))
        if (rm != null) out.add(Src(fix(rm), null))
        return out
    }

    @Synchronized
    private fun solve(p: Player?, ns: List<String>, sigs: List<String>): Pair<Map<String, String>, Map<String, String>> {
        if (ns.isEmpty() && sigs.isEmpty()) return Pair(emptyMap(), emptyMap())
        if (p == null) throw IOException("player not loaded")
        val types = ArrayList<String>()
        val requests = JSONArray()
        for ((type, list) in listOf("n" to ns, "sig" to sigs)) {
            if (list.isEmpty()) continue
            types.add(type)
            requests.put(JSONObject().put("type", type).put("challenges", JSONArray(list)))
        }
        val input = JSONObject().put("requests", requests)
        val prepared = p.prepared
        if (prepared != null) input.put("type", "preprocessed").put("preprocessed_player", prepared)
        else input.put("type", "player").put("player", p.js).put("output_preprocessed", true)

        val res = JSONObject(Solver.run(input))
        if (res.optString("type") != "result") throw IOException("solver: " + res.optString("error").take(200))
        val maps = HashMap<String, Map<String, String>>()
        val responses = res.getJSONArray("responses")
        for (i in types.indices) {
            val r = responses.getJSONObject(i)
            if (r.optString("type") != "result") throw IOException("solver ${types[i]}: " + r.optString("error").take(200))
            val data = r.getJSONObject("data")
            maps[types[i]] = data.keys().asSequence().associateWith { data.getString(it) }
        }
        res.optString("preprocessed_player").takeIf { it.isNotEmpty() }?.let {
            p.prepared = it
            p.js = null
        }
        return Pair(maps["n"] ?: emptyMap(), maps["sig"] ?: emptyMap())
    }
}

/** Chay yt-dlp-ejs trong 1 WebView an. WebView chi duoc dung tren luong giao dien, JS chay ngoai luong do. */
private object Solver {
    var app: Context? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun run(input: JSONObject): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "solver on main thread" }
        val ctx = app ?: throw IOException("solver not initialised")
        fun asset(n: String) = ctx.assets.open("solver/$n").bufferedReader().use { it.readText() }
        val setup = asset("lib.min.js") + ";\nObject.assign(globalThis, lib);\nvar require = function (n) { return lib[n] };\n" +
            asset("core.min.js") + ";\nvar solve = jsc.default || jsc;"
        val call = "(function(){try{return JSON.stringify(solve($input))}" +
            "catch(e){return JSON.stringify({type:'error',error:String(e)})}})()"
        val latch = CountDownLatch(1)
        var result: String? = null

        fun evaluate(w: WebView) = w.evaluateJavascript(call) {
            result = it
            latch.countDown()
        }

        main.post {
            try {
                val old = web
                if (old != null) evaluate(old) else {
                    val w = WebView(ctx)
                    w.settings.javaScriptEnabled = true
                    w.settings.blockNetworkLoads = true
                    var loaded = false
                    w.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            if (loaded) return
                            loaded = true
                            view.evaluateJavascript(setup, null)
                            evaluate(view)
                        }

                        // chi goi tu Android 8: tien trinh WebView bi he thong tat -> bo, lan sau tao lai
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            web = null
                            view.destroy()
                            latch.countDown()
                            return true
                        }
                    }
                    web = w
                    w.loadData("<html></html>", "text/html", "utf-8")
                }
            } catch (e: Throwable) {   // may khong co WebView
                CrashLog.soft("TV-SOLVER", e)
                latch.countDown()
            }
        }
        if (!latch.await(30, TimeUnit.SECONDS)) {
            main.post { web?.destroy(); web = null }
            throw IOException("solver timeout")
        }
        val raw = result ?: throw IOException("solver failed")
        return JSONTokener(raw).nextValue() as? String ?: throw IOException("solver: bad output")
    }
}
