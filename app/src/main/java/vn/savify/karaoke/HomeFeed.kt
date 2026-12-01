package vn.savify.karaoke

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Noi dung trang chu khong can dang nhap:
 *  - "Bai moi tu kenh ban thich": video moi nhat cua kenh yeu thich, kenh nghe nhieu, kenh dang ky (Takeout).
 *  - "Goi y cho ban": video hot tren YouTube (Thinh hanh) xen ke video ban hay xem va video lien quan.
 * Ket qua duoc nho (RAM + SharedPreferences) de lan sau mo la co ngay, lam moi ngam khi da cu.
 */
object HomeFeed {
    private const val FRESH_MS = 3 * 60 * 60 * 1000L
    private const val KEY_FEED = "feedcache"
    private const val KEY_REL = "relcache"
    private const val KEY_HOT = "hotcache"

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
    fun cachedHot(sp: SharedPreferences): Cached? = fromJson(sp.getString(KEY_HOT, null))

    fun clearCache(sp: SharedPreferences) {
        sp.edit().remove(KEY_FEED).remove(KEY_REL).remove(KEY_HOT).apply()
    }

    /** Video hot da het han (hoac chua co) -> can tai lai. */
    fun hotStale(sp: SharedPreferences): Boolean = cachedHot(sp)?.fresh() != true

    /** Video hot tren YouTube (blocking, luong IO). Con moi thi dung bo nho dem, loi mang thi dung ban cu. */
    fun hotVideos(sp: SharedPreferences): List<SearchHit> {
        val c = cachedHot(sp)
        if (c != null && c.fresh()) return c.hits
        val hits = try {
            SearchService.trending(40).filter { it.kind == "video" && !Blocked.isBlocked(it) }
        } catch (e: Throwable) {
            emptyList()
        }
        if (hits.isNotEmpty()) {
            sp.edit().putString(KEY_HOT, toJson(hits, System.currentTimeMillis())).apply()
            return hits
        }
        return c?.hits ?: emptyList()
    }

    class Pick(val hit: SearchHit, val hot: Boolean)

    /** Video ban hay xem nhat (nghe nhieu nhat), bo qua cac id trong [skip]. */
    fun watched(n: Int, skip: Set<String>): List<SearchHit> =
        PlayHistory.top(n + skip.size, 1, skip).map { it.toHit() }.filter { !Blocked.isBlocked(it) }.take(n)

    /**
     * "Goi y cho ban" dung trong o tim kiem (khong can mang): xen ke video hot da luu va video hay xem.
     * Chua co video hot thi chi co video hay xem (va nguoc lai).
     */
    fun forYou(sp: SharedPreferences, max: Int, skip: Set<String>): List<Pick> {
        val hot = (cachedHot(sp)?.hits ?: emptyList()).filter { it.videoId !in skip && !Blocked.isBlocked(it) }
        val hotIds = hot.map { it.videoId }.toSet()
        val seen = HashSet<String>(skip)
        val w = watched(max, skip).filter { it.videoId !in hotIds }
        val out = ArrayList<Pick>()
        var i = 0
        // video hot hien hanh nhat truoc, roi xen ke
        while (out.size < max && (i < hot.size || i < w.size)) {
            if (i < hot.size && seen.add(hot[i].videoId)) out.add(Pick(hot[i], true))
            if (out.size < max && i < w.size && seen.add(w[i].videoId)) out.add(Pick(w[i], false))
            i++
        }
        return out
    }

    private class Src(val q: String, val name: String)

    /** Chon toi da 8 kenh: 4 dang ky trong app + 3 nghe nhieu + 4 dang ky (dang ky xoay vong theo ngay de moi ngay thay kenh khac). */
    private fun sources(sp: SharedPreferences, favChannels: List<FavChannel>): List<Src> {
        val out = ArrayList<Src>()
        val seen = HashSet<String>()
        fun add(q: String, name: String) {
            if (out.size < 8 && seen.add(TextNorm.norm(name))) out.add(Src(q, name))
        }
        for (f in favChannels.filter { !Blocked.isBlockedChannel(it.name) }.take(4)) add("ch:" + f.videoId, f.name)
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

    private fun roundRobin(lists: List<List<SearchHit>>, seen: HashSet<String>): List<SearchHit> {
        val out = ArrayList<SearchHit>()
        var i = 0
        while (lists.any { i < it.size }) {
            for (l in lists) if (i < l.size && seen.add(l[i].videoId)) out.add(l[i])
            i++
        }
        return out
    }

    /**
     * "Goi y cho ban" (blocking, luong IO): video hot tren YouTube + video ban hay xem + video lien quan
     * toi vai bai hay nghe, xen ke nhau. [onPart] duoc goi khi co tung nhom de TV hien dan.
     */
    fun buildRelated(sp: SharedPreferences, onPart: (List<SearchHit>) -> Unit): List<SearchHit> {
        // 1) video hot (khong can lich su nghe)
        val hotAll = hotVideos(sp)
        val hot = hotAll.filter { !PlayHistory.has(it.videoId) && !Blocked.isBlocked(it) }.take(12)
        if (hot.isNotEmpty()) onPart(hot.take(6))
        // 2) video hay xem
        val hayXem = watched(8, emptySet())
        // 3) video lien quan toi vai bai hay nghe
        val seeds = ArrayList<String>()
        for (e in PlayHistory.top(8, 1, emptySet())) {
            if (seeds.size >= 2) break
            if (!Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
        }
        for (e in PlayHistory.recent(10)) {
            if (seeds.size >= 3) break
            if (e.videoId !in seeds && !Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
        }
        val rel = ArrayList<SearchHit>()
        val relSeen = HashSet<String>()
        for (id in seeds) {
            val part = ArrayList<SearchHit>()
            for (h in SearchService.related(id, 8)) {
                if (PlayHistory.has(h.videoId) || Blocked.isBlocked(h) || !relSeen.add(h.videoId)) continue
                part.add(h)
                if (part.size >= 4) break
            }
            if (part.isNotEmpty()) {
                rel.addAll(part)
                onPart(part)
            }
        }
        val all = roundRobin(listOf(hot, hayXem, rel), HashSet())
        if (all.isNotEmpty()) sp.edit().putString(KEY_REL, toJson(all, System.currentTimeMillis())).apply()
        return all
    }

    private val forYouPool: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newFixedThreadPool(4) { r ->
        Thread(r, "foryou-net").apply { isDaemon = true }
    }
    private val forYouBoss: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "foryou-boss").apply { isDaemon = true }
    }

    /**
     * \"Goi y cho ban\" KHONG GIOI HAN - MOT nguon duy nhat cho moi cho hien goi y (trang chu, trang Goi y, bang tim kiem, nut Goi y).
     * Nguon: 1) video hot YouTube  2) video ban hay xem  3) video moi cua kenh dang ky / yeu thich / nghe nhieu
     *        4) video lien quan toi cac bai hay nghe  5) het thi tim them theo cum hay tim + the loai pho bien.
     * Nhanh: cac tac vu mang chay SONG SONG (4 luong), moi lan lay ~20-40 video bo vao bo dem, [prefetch] tai san de lan
     * cuon sau co ngay; tac vu nao qua 14 giay thi bo qua thay vi lam ca danh sach dung lai.
     */
    class ForYouPager(private val sp: SharedPreferences, private val favChannels: List<FavChannel>) {
        val createdAt = System.currentTimeMillis()
        private val lock = Any()
        private val seen = HashSet<String>()
        private val delivered = ArrayList<SearchHit>()   // da dua len man hinh (de ve lai ngay khi doi trang)
        private val buffer = ArrayList<SearchHit>()      // da tai, chua hien
        private val tasks = java.util.ArrayDeque<Pair<Boolean, () -> List<SearchHit>>>() // (bo bai da nghe?, lay)
        private var built = false
        private var round = 0
        private var prefetching = false
        private val waiters = ArrayList<() -> Unit>()

        private fun task(skipHeard: Boolean, f: () -> List<SearchHit>): Pair<Boolean, () -> List<SearchHit>> = Pair(skipHeard, f)

        fun markSeen(ids: Collection<String>) { synchronized(seen) { seen.addAll(ids) } }

        /** Danh dau da hien video nay; true neu chua hien truoc do. */
        fun claim(id: String): Boolean = synchronized(seen) { seen.add(id) }

        /** Cac video da hien tu truoc (ve lai trang khong phai tai lai). */
        fun deliveredSnapshot(): List<SearchHit> = synchronized(lock) { ArrayList(delivered) }

        /** Nhan video lay tu bo nho dem luu may (chua tai mang) nhu da hien, tra ve nhung bai moi duoc nhan. */
        fun adopt(hits: List<SearchHit>): List<SearchHit> = synchronized(lock) {
            val out = ArrayList<SearchHit>()
            for (h in hits) if (!Blocked.isBlocked(h) && claim(h.videoId)) out.add(h)
            delivered.addAll(out)
            out
        }

        /** Co san noi dung (da hien hoac da tai san) -> ve ngay duoc, khong can mang. */
        fun hasContent(): Boolean = synchronized(lock) { delivered.isNotEmpty() || buffer.isNotEmpty() }

        /** Xem truoc toi da [max] video (khong dung mang, khong lay ra khoi bo dem) cho bang goi y trong o tim kiem. */
        fun peek(max: Int, skip: Set<String>): List<SearchHit> = synchronized(lock) {
            val out = ArrayList<SearchHit>()
            for (h in delivered) { if (out.size >= max) break; if (h.videoId !in skip && !Blocked.isBlocked(h)) out.add(h) }
            for (h in buffer) { if (out.size >= max) break; if (h.videoId !in skip && !Blocked.isBlocked(h)) out.add(h) }
            out
        }

        private fun build() {
            built = true
            // nhanh truoc (khong mang / co bo nho dem), tac vu mang nang (related) sau
            tasks.add(task(false) { watched(12, emptySet()) })
            tasks.add(task(false) { hotVideos(sp) })
            for (src in sources(sp, favChannels)) {
                tasks.add(task(true) {
                    SearchService.search(src.q, 0, false).first.filter { it.kind == "video" }.take(6)
                })
            }
            val seeds = ArrayList<String>()
            for (e in PlayHistory.top(12, 1, emptySet())) if (!Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
            for (e in PlayHistory.recent(12)) if (e.videoId !in seeds && !Blocked.isBlocked(e.toHit())) seeds.add(e.videoId)
            for (id in seeds.take(16)) tasks.add(task(true) { SearchService.related(id, 12) })
        }

        private val BASES = listOf(
            "nhạc hot", "nhạc trẻ", "nhạc remix", "nhạc vàng", "nhạc bolero", "nhạc không lời", "nhạc chill lofi",
            "nhạc trữ tình", "nhạc quê hương", "nhạc thiền", "nhạc acoustic", "nhạc EDM", "nhạc xuân", "nhạc US UK",
            "nhạc Hàn Quốc", "nhạc Hoa lời Việt", "karaoke", "live concert", "nhạc phim", "nhạc cho ngủ ngon"
        )
        private val SUFFIX = listOf("", " hay nhất", " mới nhất", " tuyển chọn", " liên khúc", " 2026", " playlist", " thư giãn")

        private fun refill() {
            val r = round++
            val sfx = SUFFIX[r % SUFFIX.size]
            val page = r / SUFFIX.size
            // cum hay tim cua nguoi dung truoc, roi den the loai pho bien (so cum xen ke xoay vong theo vong)
            val mine = try { QueryStats.recall(sp, 5) } catch (e: Throwable) { emptyList() }
            for (q in mine) tasks.add(task(true) { SearchService.search(q, 1 + r, false).first.filter { it.kind == "video" } })
            val off = (r * 5) % BASES.size
            for (k in 0 until 5) {
                val b = BASES[(off + k) % BASES.size]
                tasks.add(task(true) { SearchService.search(b + sfx, page, false).first.filter { it.kind == "video" } })
            }
        }

        /** Chay toi da 4 tac vu SONG SONG, xen ke ket qua cua chung cho da dang. Goi khi dang giu [lock]. */
        private fun fetchBatch(): List<SearchHit> {
            if (!built) build()
            if (tasks.isEmpty()) refill()
            val jobs = ArrayList<Pair<Boolean, java.util.concurrent.Future<List<SearchHit>>>>()
            while (jobs.size < 4) {
                val t = tasks.poll() ?: break
                jobs.add(Pair(t.first, forYouPool.submit(java.util.concurrent.Callable<List<SearchHit>> {
                    try { t.second() } catch (e: Throwable) { emptyList() }
                })))
            }
            val deadline = System.currentTimeMillis() + 14_000L
            val lists = ArrayList<List<SearchHit>>()
            for ((skipHeard, f) in jobs) {
                val got: List<SearchHit> = try {
                    f.get(maxOf(1L, deadline - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS)
                } catch (e: Throwable) {
                    f.cancel(true)
                    emptyList()
                }
                lists.add(got.filter { it.kind == "video" && !Blocked.isBlocked(it) && !(skipHeard && PlayHistory.has(it.videoId)) })
            }
            val out = ArrayList<SearchHit>()
            var i = 0
            while (lists.any { i < it.size }) {
                for (l in lists) if (i < l.size && claim(l[i].videoId)) out.add(l[i])
                i++
            }
            return out
        }

        private fun fill(target: Int) {
            var empty = 0
            var guard = 0
            while (buffer.size < target && guard++ < 6) {
                val got = fetchBatch()
                if (got.isEmpty()) { if (++empty >= 2) break } else { empty = 0; buffer.addAll(got) }
            }
        }

        /** Them [minCount] video moi (co the it hon neu mang loi; rong = chua tai duoc). Blocking, luong IO. */
        fun next(minCount: Int): List<SearchHit> {
            val out: List<SearchHit>
            synchronized(lock) {
                fill(minCount)
                val take = minOf(minCount, buffer.size)
                out = ArrayList(buffer.subList(0, take))
                buffer.subList(0, take).clear()
                delivered.addAll(out)
                if (out.isNotEmpty()) sp.edit().putString(KEY_REL, toJson(delivered.takeLast(60), System.currentTimeMillis())).apply()
            }
            prefetch(null)
            return out
        }

        /** Tai san ngam cho den khi bo dem co ~[ahead] video; [onReady] goi (luong nen) khi xong. */
        fun prefetch(onReady: (() -> Unit)?, ahead: Int = 14) {
            synchronized(waiters) {
                if (onReady != null) waiters.add(onReady)
                if (prefetching) return
                prefetching = true
            }
            forYouBoss.execute {
                try {
                    synchronized(lock) { if (buffer.size < ahead) fill(ahead) }
                } catch (e: Throwable) {
                    CrashLog.soft("FORYOU-PREFETCH", e)
                }
                val cbs: List<() -> Unit>
                synchronized(waiters) { prefetching = false; cbs = ArrayList(waiters); waiters.clear() }
                for (cb in cbs) try { cb() } catch (e: Throwable) { }
            }
        }
    }
}
