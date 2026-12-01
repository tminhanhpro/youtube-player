package vn.savify.karaoke

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Noi dung trang chu khong can dang nhap:
 *  - "Bai moi tu kenh ban thich": video moi nhat cua kenh yeu thich, kenh nghe nhieu, kenh dang ky (Takeout).
 *  - "Goi y cho ban": video lien quan toi bai ban hay nghe.
 * Ket qua duoc nho (RAM + SharedPreferences) de lan sau mo la co ngay, lam moi ngam khi da cu.
 */
object HomeFeed {
    private const val FRESH_MS = 3 * 60 * 60 * 1000L
    private const val KEY_FEED = "feedcache"
    private const val KEY_REL = "relcache"

    class Cached(val hits: List<SearchHit>, val ts: Long) {
        fun fresh(): Boolean = System.currentTimeMillis() - ts < FRESH_MS
    }

    private fun toJson(hits: List<SearchHit>, ts: Long): String {
        val arr = JSONArray()
        for (h in hits.take(60)) {
            arr.put(JSONObject().put("i", h.videoId).put("t", h.title).put("c", h.channel).put("d", h.durationSec))
        }
        return JSONObject().put("ts", ts).put("items", arr).toString()
    }

    private fun fromJson(txt: String?): Cached? {
        if (txt == null) return null
        return try {
            val o = JSONObject(txt)
            val arr = o.optJSONArray("items") ?: return null
            val out = ArrayList<SearchHit>()
            for (i in 0 until arr.length()) {
                val x = arr.optJSONObject(i) ?: continue
                val id = x.optString("i")
                if (id.isNotBlank()) out.add(SearchHit(id, x.optString("t"), x.optString("c"), x.optInt("d", 0)))
            }
            if (out.isEmpty()) null else Cached(out, o.optLong("ts", 0L))
        } catch (e: Exception) {
            null
        }
    }

    fun cachedFeed(sp: SharedPreferences): Cached? = fromJson(sp.getString(KEY_FEED, null))
    fun cachedRelated(sp: SharedPreferences): Cached? = fromJson(sp.getString(KEY_REL, null))

    fun clearCache(sp: SharedPreferences) {
        sp.edit().remove(KEY_FEED).remove(KEY_REL).apply()
    }

    private class Src(val q: String, val name: String)

    /** Chon toi da 8 kenh: 3 yeu thich + 3 nghe nhieu + 4 dang ky (dang ky xoay vong theo ngay de moi ngay thay kenh khac). */
    private fun sources(sp: SharedPreferences, favChannels: List<FavChannel>): List<Src> {
        val out = ArrayList<Src>()
        val seen = HashSet<String>()
        fun add(q: String, name: String) {
            if (out.size < 8 && seen.add(TextNorm.norm(name))) out.add(Src(q, name))
        }
        for (f in favChannels.filter { !Blocked.isBlockedChannel(it.name) }.take(3)) add("ch:" + f.videoId, f.name)
        for (c in PlayHistory.topChannels(10)) {
            if (out.size >= 6) break
            if (Blocked.isBlockedChannel(c.first)) continue
            add("ch:" + c.second, c.first)
        }
        val subs = Subs.load(sp).filter { !Blocked.isBlockedChannel(it.name) }
        if (subs.isNotEmpty()) {
            val off = ((System.currentTimeMillis() / 86_400_000L) % subs.size).toInt()
            for (k in 0 until minOf(subs.size, 4)) {
                val s = subs[(off + k) % subs.size]
                add("uc:" + s.id, s.name)
            }
        }
        return out
    }

    fun hasFeedSources(sp: SharedPreferences, favChannels: List<FavChannel>): Boolean =
        sources(sp, favChannels).isNotEmpty()

    /**
     * Tai video moi cua cac kenh (blocking, goi tu luong IO). [onPart] duoc goi sau moi kenh de TV hien dan.
     * Bo qua video da nghe roi. Luu ket qua vao bo nho dem.
     */
    fun buildFeed(sp: SharedPreferences, favChannels: List<FavChannel>, onPart: (List<SearchHit>) -> Unit): List<SearchHit> {
        val all = ArrayList<SearchHit>()
        val seen = HashSet<String>()
        for (src in sources(sp, favChannels)) {
            try {
                val r = SearchService.search(src.q, 0, false)
                val part = ArrayList<SearchHit>()
                for (h in r.first) {
                    if (h.kind != "video" || PlayHistory.has(h.videoId) || Blocked.isBlocked(h) || !seen.add(h.videoId)) continue
                    part.add(h)
                    if (part.size >= 3) break
                }
                if (part.isNotEmpty()) {
                    all.addAll(part)
                    onPart(part)
                }
            } catch (e: Throwable) {
                // 1 kenh loi thi bo qua, lay kenh khac
            }
        }
        if (all.isNotEmpty()) sp.edit().putString(KEY_FEED, toJson(all, System.currentTimeMillis())).apply()
        return all
    }

    /** Video lien quan toi vai bai hay nghe (blocking, luong IO). */
    fun buildRelated(sp: SharedPreferences, onPart: (List<SearchHit>) -> Unit): List<SearchHit> {
        val seeds = ArrayList<String>()
        for (e in PlayHistory.top(8, 1, emptySet())) {
            if (seeds.size >= 2) break
            if (!Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
        }
        for (e in PlayHistory.recent(10)) {
            if (seeds.size >= 3) break
            if (e.videoId !in seeds && !Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
        }
        val all = ArrayList<SearchHit>()
        val seen = HashSet<String>()
        for (id in seeds) {
            val part = ArrayList<SearchHit>()
            for (h in SearchService.related(id, 8)) {
                if (PlayHistory.has(h.videoId) || Blocked.isBlocked(h) || !seen.add(h.videoId)) continue
                part.add(h)
                if (part.size >= 4) break
            }
            if (part.isNotEmpty()) {
                all.addAll(part)
                onPart(part)
            }
        }
        if (all.isNotEmpty()) sp.edit().putString(KEY_REL, toJson(all, System.currentTimeMillis())).apply()
        return all
    }
}
