package vn.savify.karaoke

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.schabi.newpipe.extractor.ServiceList
import java.util.concurrent.TimeUnit

/**
 * Goi y tu khoa khi go (giong o tim kiem tren YouTube). Khong can dang nhap.
 * Cach 1: goi thang dich vu goi y cua YouTube bang OkHttp. Cach 2 (du phong): NewPipe Extractor.
 * Loi mang -> tra ve danh sach rong (TV van co goi y trong may tu lich su).
 */
object Suggest {
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val cache = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > 80
    }

    private fun parse(txt: String): List<String> {
        return try {
            val arr = JSONArray(txt.trim())
            val l = arr.optJSONArray(1) ?: return emptyList()
            val res = ArrayList<String>()
            for (i in 0 until l.length()) {
                val s = l.optString(i, "").trim()
                if (s.isNotEmpty()) res.add(s)
            }
            res
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Blocking (goi tu luong IO). */
    fun online(q: String): List<String> {
        val text = q.trim()
        if (text.length < 2) return emptyList()
        val key = text.lowercase()
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null) return hit
        }
        var out: List<String> = emptyList()
        try {
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=vi&gl=VN&q=" +
                java.net.URLEncoder.encode(text, "UTF-8")
            val rq = Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
                .build()
            client.newCall(rq).execute().use { r ->
                if (r.isSuccessful) {
                    val bytes = r.body?.bytes() ?: ByteArray(0)
                    out = parse(String(bytes, Charsets.UTF_8))
                }
            }
        } catch (e: Exception) {
        }
        if (out.isEmpty()) {
            try {
                Np.init()
                out = ServiceList.YouTube.suggestionExtractor.suggestionList(text).filter { it.isNotBlank() }
            } catch (e: Throwable) {
            }
        }
        if (out.isNotEmpty()) synchronized(cache) { cache[key] = out }
        return out
    }
}
