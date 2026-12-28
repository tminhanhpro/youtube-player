package vn.savify.karaoke

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Cac lenh YouTube co dang nhap: ten tai khoan, lich su, ghi da xem. Chan luong. */
object YtAccountApi {
    private const val VERSION = "7.20260707.07.00"

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun api(path: String, body: JSONObject, token: String): JSONObject {
        val client = JSONObject().put("clientName", "TVHTML5").put("clientVersion", VERSION)
            .put("deviceMake", "Samsung").put("deviceModel", "SmartTV")
            .put("userAgent", TvFallback.UA).put("hl", "vi").put("gl", "VN")
        body.put("context", JSONObject().put("client", client))
        val rq = Request.Builder().url("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", TvFallback.UA)
            .header("Authorization", "Bearer $token")
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", VERSION)
            .build()
        http.newCall(rq).execute().use { r ->
            if (!r.isSuccessful) throw IOException("$path HTTP ${r.code}")
            return JSONObject(r.body?.string() ?: throw IOException("empty"))
        }
    }

    /** Duyet moi object JSON long nhau theo dung thu tu. */
    private fun walk(x: Any?, f: (JSONObject) -> Unit) {
        if (x is JSONObject) {
            f(x)
            val k = x.keys()
            while (k.hasNext()) walk(x.opt(k.next()), f)
        } else if (x is JSONArray) {
            for (i in 0 until x.length()) walk(x.opt(i), f)
        }
    }

    private fun textOf(o: JSONObject?): String {
        if (o == null) return ""
        val s = o.optString("simpleText")
        if (s.isNotEmpty()) return s
        val r = o.optJSONArray("runs") ?: return ""
        return (0 until r.length()).joinToString("") { r.optJSONObject(it)?.optString("text").orEmpty() }
    }

    /** (ten, dong phu) cua tai khoan dang duoc chon. */
    fun accountName(token: String): Pair<String, String>? {
        var out: Pair<String, String>? = null
        walk(api("account/accounts_list", JSONObject(), token)) { o ->
            if (out == null && o.optBoolean("isSelected")) {
                val n = textOf(o.optJSONObject("accountName"))
                if (n.isNotEmpty()) out = Pair(n, textOf(o.optJSONObject("accountByline")))
            }
        }
        return out
    }

    private fun duration(s: String): Int {
        if (!Regex("\\d{1,2}(:\\d{2}){1,2}").matches(s)) return 0
        return s.split(':').fold(0) { a, p -> a * 60 + p.toInt() }
    }

    private fun hit(t: JSONObject): SearchHit? {
        val id = t.optString("contentId")
        if (!Util.ID_RE.matches(id)) return null
        val meta = t.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
        val title = textOf(meta?.optJSONObject("title"))
        if (title.isEmpty()) return null
        val channel = textOf(
            meta?.optJSONArray("lines")?.optJSONObject(0)?.optJSONObject("lineRenderer")?.optJSONArray("items")
                ?.optJSONObject(0)?.optJSONObject("lineItemRenderer")?.optJSONObject("text")
        )
        var dur = 0
        walk(t.optJSONObject("header")) { o ->
            o.optJSONObject("thumbnailOverlayTimeStatusRenderer")?.let { dur = duration(textOf(it.optJSONObject("text"))) }
        }
        return SearchHit(id, title, channel, dur)
    }

    /** Lich su YouTube, moi xem truoc. Toi da 20 trang / 500 video. Trang sau loi thi tra phan da co. */
    fun history(token: String): List<SearchHit> {
        val out = LinkedHashMap<String, SearchHit>()
        var cont: String? = null
        for (page in 0 until 20) {
            val body = if (cont == null) JSONObject().put("browseId", "FEhistory") else JSONObject().put("continuation", cont)
            val j = try { api("browse", body, token) } catch (e: Exception) { if (page == 0) throw e else break }
            var next: String? = null
            walk(j) { o ->
                o.optJSONObject("tileRenderer")?.let { t -> hit(t)?.let { out.putIfAbsent(it.videoId, it) } }
                o.optJSONObject("nextContinuationData")?.optString("continuation")?.takeIf { it.isNotEmpty() }?.let { next = it }
                o.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotEmpty() }?.let { next = it }
            }
            if (next == null || next == cont || out.size >= 500) break
            cont = next
        }
        return out.values.take(500)
    }

    private val marked = ConcurrentHashMap<String, Long>()

    /** Bao YouTube video da xem (goi tu luong nen, loi thi bo qua). Moi tai khoan 1 lan / 10 phut / video. */
    fun markWatched(videoId: String) {
        if (!GoogleAccount.historyEnabled) return
        val acc = GoogleAccount.current() ?: return
        val k = acc.uid + "|" + videoId
        val now = System.currentTimeMillis()
        if (now - (marked[k] ?: 0L) < 10 * 60_000) return
        try {
            val token = GoogleAccount.token()
            if (token.isEmpty()) return
            val body = JSONObject().put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true)
            TvFallback.signatureTimestamp()?.let {
                body.put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("signatureTimestamp", it)))
            }
            val url = api("player", body, token).optJSONObject("playbackTracking")
                ?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl").orEmpty()
            if (!url.startsWith("https://")) return
            val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
            val cpn = (1..16).map { abc.random() }.joinToString("")
            val full = url + (if (url.contains('?')) "&" else "?") + "ver=2&c=TVHTML5&cpn=$cpn"
            http.newCall(
                Request.Builder().url(full).header("User-Agent", TvFallback.UA).header("Authorization", "Bearer $token").build()
            ).execute().use { if (it.isSuccessful) marked[k] = now }
        } catch (e: Exception) {
            CrashLog.soft("GG-WATCHED", e)
        }
    }

    /** Tai lich su va them bai CHUA CO vao app. Tra ve so bai moi. */
    fun importHistory(): Int {
        if (!GoogleAccount.historyEnabled) return 0
        val token = GoogleAccount.token()
        if (token.isEmpty()) return 0
        val hits = history(token)
        // Trong luc tai ma nguoi dung tat cong tac thi khong do vao
        if (!GoogleAccount.historyEnabled) return 0
        val added = PlayHistory.addOlder(hits)
        PlayLog.addOlder(hits, 200)
        return added
    }
}
