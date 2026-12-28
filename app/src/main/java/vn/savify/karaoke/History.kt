package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Calendar

/** Chuan hoa chu de so khop: bo dau tieng Viet, chu thuong, chi con chu + so cach nhau 1 dau cach. */
object TextNorm {
    private val MARKS = Regex("\\p{M}+")
    private val NONALNUM = Regex("[^a-z0-9]+")

    fun norm(s: String): String {
        val d = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace('đ', 'd')
        return NONALNUM.replace(d, " ").trim()
    }

    /** Chu cai dau cua tung tu: "lac troi" -> "lt". */
    fun initials(norm: String): String {
        val sb = StringBuilder()
        for (w in norm.split(' ')) if (w.isNotEmpty()) sb.append(w[0])
        return sb.toString()
    }
}

/**
 * Mot video trong lich su nghe.
 * plays = so lan nghe that su trong app (nghe >= 20 giay), imp = so lan xem nhap tu Google Takeout.
 */
class HistEntry(
    val videoId: String,
    var title: String,
    var channel: String,
    var durationSec: Int,
    var plays: Int,
    var imp: Int,
    var last: Long
) {
    val total: Int get() = plays + imp

    // bo nho dem chu da chuan hoa (tinh 1 lan, doi tieu de thi xoa)
    @Volatile private var nt: String? = null
    @Volatile private var ni: String? = null
    @Volatile private var nc: String? = null

    fun resetNorm() { nt = null; ni = null; nc = null }

    private fun prep() {
        if (nt == null) {
            val t = TextNorm.norm(title)
            ni = TextNorm.initials(t)
            nc = TextNorm.norm(channel)
            nt = t
        }
    }

    fun normTitle(): String { prep(); return nt ?: "" }
    fun initialsOfTitle(): String { prep(); return ni ?: "" }
    fun normChannel(): String { prep(); return nc ?: "" }

    fun toHit(): SearchHit = SearchHit(videoId, title, channel, durationSec)
}

/**
 * Lich su nghe luu tren TV (file filesDir/play_history.json). Khong can dang nhap YouTube.
 * Moi bai nghe duoc >= 20 giay se duoc ghi lai; co the nhap them lich su cu tu Google Takeout.
 */
object PlayHistory {
    private const val MAX = 3000
    private val lock = Any()
    private val map = LinkedHashMap<String, HistEntry>()
    private var file: File? = null
    private var loaded = false

    /** Nap lai tu file (sau khi doi profile). */
    fun reload(ctx: Context) {
        synchronized(lock) { loaded = false; map.clear() }
        init(ctx)
    }

    fun init(ctx: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val f = File(ctx.filesDir, "play_history.json")
            file = f
            try {
                if (f.exists()) {
                    val arr = JSONArray(f.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("i")
                        if (id.isBlank()) continue
                        map[id] = HistEntry(
                            id, o.optString("t"), o.optString("c"), o.optInt("d", 0),
                            o.optInt("p", 0), o.optInt("m", 0), o.optLong("l", 0L)
                        )
                    }
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun saveLocked() {
        val f = file ?: return
        try {
            val arr = JSONArray()
            for (e in map.values) {
                arr.put(
                    JSONObject().put("i", e.videoId).put("t", e.title).put("c", e.channel)
                        .put("d", e.durationSec).put("p", e.plays).put("m", e.imp).put("l", e.last)
                )
            }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (e: Exception) {
        }
    }

    private fun pruneLocked() {
        if (map.size <= MAX) return
        val drop = map.values.sortedWith(compareBy<HistEntry> { it.total }.thenBy { it.last })
            .take(map.size - MAX)
        for (e in drop) map.remove(e.videoId)
    }

    fun size(): Int = synchronized(lock) { map.size }

    fun has(videoId: String): Boolean = synchronized(lock) { map.containsKey(videoId) }

    /** Ghi nhan 1 lan nghe (goi khi bai da phat >= 20 giay). */
    fun record(videoId: String, title: String, channel: String, durationSec: Int) {
        if (videoId.isBlank() || title.isBlank()) return
        synchronized(lock) {
            val e = map[videoId] ?: HistEntry(videoId, title, channel, durationSec, 0, 0, 0L)
            e.plays += 1
            e.last = System.currentTimeMillis()
            if (!title.startsWith("YouTube · ") && title != e.title) {
                e.title = title
                e.resetNorm()
            }
            if (channel.isNotBlank() && channel != e.channel) {
                e.channel = channel
                e.resetNorm()
            }
            if (durationSec > 0) e.durationSec = durationSec
            map[videoId] = e
            pruneLocked()
            saveLocked()
        }
        CloudSync.touch()
    }

    /** Nghe gan day nhat truoc. */
    fun recent(n: Int): List<HistEntry> = synchronized(lock) {
        map.values.sortedByDescending { it.last }.take(n)
    }

    /** Nghe nhieu nhat (it nhat [minTotal] lan), bo qua cac id trong [skip]. */
    fun top(n: Int, minTotal: Int, skip: Set<String>): List<HistEntry> = synchronized(lock) {
        map.values.filter { it.total >= minTotal && it.videoId !in skip }
            .sortedWith(compareByDescending<HistEntry> { it.total }.thenByDescending { it.last })
            .take(n)
    }

    /** Kenh nghe nhieu nhat: (ten kenh, ma 1 video cua kenh de mo bang "ch:<ma>"). */
    fun topChannels(n: Int): List<Pair<String, String>> = synchronized(lock) {
        val sum = HashMap<String, Int>()
        val vid = HashMap<String, String>()
        val lastTs = HashMap<String, Long>()
        for (e in map.values) {
            val ch = e.channel.trim()
            if (ch.isEmpty()) continue
            sum[ch] = (sum[ch] ?: 0) + e.total
            if ((lastTs[ch] ?: -1L) < e.last) {
                lastTs[ch] = e.last
                vid[ch] = e.videoId
            }
        }
        sum.entries.sortedByDescending { it.value }.take(n).mapNotNull { en ->
            val v = vid[en.key]
            if (v == null) null else Pair(en.key, v)
        }
    }

    fun all(): List<HistEntry> = synchronized(lock) { ArrayList(map.values) }

    /** Them bai tu lich su YouTube (moi xem truoc): bai da co giu nguyen, bai moi xep sau bai nghe trong app. */
    fun addOlder(hits: List<SearchHit>): Int {
        var n = 0
        synchronized(lock) {
            var t = map.values.filter { it.last > 0 }.minOfOrNull { it.last } ?: System.currentTimeMillis()
            for (h in hits) {
                if (map.containsKey(h.videoId) || map.size >= MAX) continue
                t -= 1000
                map[h.videoId] = HistEntry(h.videoId, h.title, h.channel, h.durationSec, 0, 1, t)
                n++
            }
            if (n > 0) saveLocked()
        }
        if (n > 0) CloudSync.touch()
        return n
    }

    /** Nhap lich su tu Takeout: dat lai so lan "imp" (nhap lai cung 1 file khong bi nhan doi). */
    fun importEntries(list: List<HistEntry>): Int {
        synchronized(lock) {
            for (n in list) {
                val e = map[n.videoId]
                if (e == null) {
                    map[n.videoId] = HistEntry(n.videoId, n.title, n.channel, n.durationSec, 0, n.imp, n.last)
                } else {
                    e.imp = n.imp
                    if (n.last > e.last) e.last = n.last
                    if (e.title.isBlank() && n.title.isNotBlank()) { e.title = n.title; e.resetNorm() }
                    if (e.channel.isBlank() && n.channel.isNotBlank()) { e.channel = n.channel; e.resetNorm() }
                }
            }
            pruneLocked()
            saveLocked()
            CloudSync.touch()
            return map.size
        }
    }

    fun clear() {
        synchronized(lock) {
            map.clear()
            saveLocked()
        }
        CloudSync.noteHistClear()
    }

    /** Cho Dong bo: moi bai da nghe (n = tong so lan nghe, gom ca phan nhap tu Takeout; m = phan nhap tu Takeout). */
    fun syncExport(): List<SyncCore.HE> = synchronized(lock) {
        map.values.filter { it.total > 0 }.map {
            SyncCore.HE(it.videoId, it.title, it.channel, it.durationSec, it.total, it.imp, it.last, null)
        }
    }

    /** Cho Dong bo: thay toan bo lich su bang danh sach da gop (gom ban cua TV nay + cac TV khac). */
    fun syncReplace(list: List<SyncCore.HE>) {
        synchronized(lock) {
            map.clear()
            for (e in list) {
                val m = minOf(e.m, e.n)
                map[e.i] = HistEntry(e.i, e.t, e.c, e.d, e.n - m, m, e.l)
            }
            pruneLocked()
            saveLocked()
        }
    }
}

/** Cac cum tu da tim (TV + dien thoai). Moi nhat truoc. Luu o khoa "qhist" trong settings. */
object SearchHistory {
    private const val KEY = "qhist"
    private const val MAX = 300

    @Synchronized
    fun load(sp: SharedPreferences): MutableList<String> {
        val out = ArrayList<String>()
        try {
            val arr = JSONArray(sp.getString(KEY, null) ?: return out)
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) out.add(s)
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun save(sp: SharedPreferences, list: List<String>) {
        val arr = JSONArray()
        for (s in list.take(MAX)) arr.put(s)
        sp.edit().putString(KEY, arr.toString()).apply()
    }

    private fun ok(s: String): Boolean {
        if (s.isEmpty()) return false
        if (s.startsWith("pl:") || s.startsWith("ch:") || s.startsWith("uc:")) return false
        if (s.contains("youtu")) return false
        return true
    }

    @Synchronized
    fun add(sp: SharedPreferences, q: String) {
        val s = Cats.clean(q, 120)
        if (!ok(s)) return
        val list = load(sp)
        list.removeAll { it.equals(s, true) }
        list.add(0, s)
        save(sp, list)
        QueryStats.bump(sp, s)
        TimeHabits.record(sp, s)
    }

    /** Them nhieu cum (cu hon cac cum dang co), bo trung. Tra ve so cum them moi. */
    @Synchronized
    fun addOlder(sp: SharedPreferences, qs: List<String>): Int {
        val list = load(sp)
        val have = HashSet<String>()
        for (x in list) have.add(x.lowercase())
        var n = 0
        for (raw in qs) {
            val s = Cats.clean(raw, 120)
            if (!ok(s) || !have.add(s.lowercase())) continue
            list.add(s)
            n++
        }
        save(sp, list)
        return n
    }

    @Synchronized
    fun clear(sp: SharedPreferences) {
        sp.edit().remove(KEY).apply()
    }
}

/** Dem so lan tim tung cum (khoa "qcount") de chon hang "Tim lai" tren Trang chu. */
object QueryStats {
    private const val KEY = "qcount"

    private fun loadObj(sp: SharedPreferences): JSONObject =
        try { JSONObject(sp.getString(KEY, null) ?: "{}") } catch (e: Exception) { JSONObject() }

    @Synchronized
    fun bump(sp: SharedPreferences, q: String) {
        val k = q.trim().lowercase()
        if (k.isEmpty()) return
        val o = loadObj(sp)
        o.put(k, o.optInt(k, 0) + 1)
        if (o.length() > 400) {
            val ks = ArrayList<String>()
            val it = o.keys()
            while (it.hasNext()) ks.add(it.next())
            ks.sortBy { o.optInt(it, 0) }
            for (x in ks.take(o.length() - 300)) o.remove(x)
        }
        sp.edit().putString(KEY, o.toString()).apply()
    }

    @Synchronized
    private fun counts(sp: SharedPreferences): Map<String, Int> {
        val o = loadObj(sp)
        val m = HashMap<String, Int>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            m[k] = o.optInt(k, 0)
        }
        return m
    }

    /** Toan bo bo dem (khoa chu thuong -> so lan tim), de sap xep goi y theo thoi quen. */
    fun all(sp: SharedPreferences): Map<String, Int> = counts(sp)

    /** Cac cum da tim tu [minCount] lan tro len (hien theo chu goc), tim nhieu nhat truoc. */
    fun top(sp: SharedPreferences, n: Int, minCount: Int): List<String> {
        val cnt = counts(sp)
        return SearchHistory.load(sp).filter { (cnt[it.lowercase()] ?: 0) >= minCount }
            .sortedByDescending { cnt[it.lowercase()] ?: 0 }.take(n)
    }

    /**
     * Toi da [n] cum cho hang "Tim lai": 3 cum moi tim gan day nhat, tiep theo la cum tim nhieu nhat (tu 2 lan),
     * con thieu thi lay them cum gan day.
     */
    fun recall(sp: SharedPreferences, n: Int): List<String> {
        val recent = SearchHistory.load(sp)
        val cnt = counts(sp)
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        for (q in recent.take(3)) if (out.size < n && seen.add(q.lowercase())) out.add(q)
        val top = recent.filter { (cnt[it.lowercase()] ?: 0) >= 2 }.sortedByDescending { cnt[it.lowercase()] ?: 0 }
        for (q in top) if (out.size < n && seen.add(q.lowercase())) out.add(q)
        for (q in recent) if (out.size < n && seen.add(q.lowercase())) out.add(q)
        return out
    }
}

/**
 * Nho the loai (chip "Tim nhanh") hay tim theo khung gio: sang 5-11h, chieu 11-17h, toi 17-22h, khuya 22-5h.
 * Tu 2 lan tim trong cung khung gio tro len, chip do duoc day len dau hang Tim nhanh vao khung gio do. Khoa "tslots".
 */
object TimeHabits {
    private const val KEY = "tslots"

    fun slot(): Int = slotAt(System.currentTimeMillis())

    /** Khung gio (0 sang, 1 trua-chieu, 2 toi, 3 khuya) cua 1 thoi diem; cung cach chia voi app Tizen. */
    fun slotAt(ts: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        val h = cal.get(Calendar.HOUR_OF_DAY)
        return when {
            h in 5..10 -> 0
            h in 11..16 -> 1
            h in 17..21 -> 2
            else -> 3
        }
    }

    private fun loadObj(sp: SharedPreferences): JSONObject =
        try { JSONObject(sp.getString(KEY, null) ?: "{}") } catch (e: Exception) { JSONObject() }

    private fun matchQuick(quick: List<Quick>, q: String): Quick? {
        val qn = TextNorm.norm(q)
        if (qn.isEmpty()) return null
        quick.firstOrNull { TextNorm.norm(it.q) == qn }?.let { return it }
        quick.firstOrNull { val nn = TextNorm.norm(it.name); nn.length >= 3 && qn.contains(nn) }?.let { return it }
        return quick.firstOrNull { qn.length >= 4 && TextNorm.norm(it.q).contains(qn) }
    }

    @Synchronized
    fun record(sp: SharedPreferences, q: String) {
        val quick = QuickChips.load(sp)
        val m = matchQuick(quick, q) ?: return
        val o = loadObj(sp)
        val sk = slot().toString()
        val so = o.optJSONObject(sk) ?: JSONObject()
        so.put(m.name, so.optInt(m.name, 0) + 1)
        // dem qua lon thi giam mot nua de thoi quen moi con doi duoc
        var big = false
        val it = so.keys()
        while (it.hasNext()) if (so.optInt(it.next(), 0) > 60) big = true
        if (big) {
            val ks = ArrayList<String>()
            val it2 = so.keys()
            while (it2.hasNext()) ks.add(it2.next())
            for (k in ks) so.put(k, so.optInt(k, 0) / 2)
        }
        o.put(sk, so)
        sp.edit().putString(KEY, o.toString()).apply()
    }

    /** Tra ve (danh sach chip da sap xep, ten cac chip duoc day len dau theo khung gio hien tai). */
    @Synchronized
    fun order(sp: SharedPreferences, quick: List<Quick>): Pair<List<Quick>, Set<String>> {
        val so = loadObj(sp).optJSONObject(slot().toString()) ?: return Pair(quick, emptySet())
        val promoted = quick.filter { so.optInt(it.name, 0) >= 2 }
            .sortedByDescending { so.optInt(it.name, 0) }.take(3)
        if (promoted.isEmpty()) return Pair(quick, emptySet())
        val rest = quick.filter { q -> promoted.none { it === q } }
        return Pair(promoted + rest, promoted.map { it.name }.toSet())
    }
}

/** Bai / kenh nguoi dung bao "dung goi y bai kieu nay": Radio (Bai giong bai nay), Goi y cho ban, Bai moi tu kenh va Mix se tranh. Khoa "blocked". */
data class BlockItem(val type: String, val key: String, val label: String) // type: "ch" (kenh) | "v" (1 bai)

object Blocked {
    private const val KEY = "blocked"
    private val lock = Any()
    @Volatile private var sp: SharedPreferences? = null
    @Volatile private var items: List<BlockItem>? = null

    fun init(prefs: SharedPreferences) {
        sp = prefs
        items = null
    }

    private fun list(): List<BlockItem> {
        items?.let { return it }
        synchronized(lock) {
            items?.let { return it }
            val out = ArrayList<BlockItem>()
            try {
                val arr = JSONArray(sp?.getString(KEY, null) ?: "[]")
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val k = o.optString("k")
                    if (k.isNotBlank()) out.add(BlockItem(o.optString("t"), k, o.optString("l")))
                }
            } catch (e: Exception) {
            }
            items = out
            return out
        }
    }

    private fun saveList(l: List<BlockItem>) {
        items = l
        val arr = JSONArray()
        for (b in l) arr.put(JSONObject().put("t", b.type).put("k", b.key).put("l", b.label))
        sp?.edit()?.putString(KEY, arr.toString())?.apply()
    }

    fun all(): List<BlockItem> = ArrayList(list())

    fun isBlocked(h: SearchHit): Boolean {
        val l = list()
        if (l.isEmpty()) return false
        val ck = if (h.channel.isBlank()) "" else TextNorm.norm(h.channel)
        for (b in l) {
            if (b.type == "v" && b.key == h.videoId) return true
            if (b.type == "ch" && ck.isNotEmpty() && b.key == ck) return true
        }
        return false
    }

    fun isBlockedChannel(name: String): Boolean {
        val l = list()
        if (l.isEmpty() || name.isBlank()) return false
        val ck = TextNorm.norm(name)
        return l.any { it.type == "ch" && it.key == ck }
    }

    fun blockChannel(name: String) {
        val k = TextNorm.norm(name)
        if (k.isEmpty()) return
        synchronized(lock) {
            val l = ArrayList(list())
            if (l.none { it.type == "ch" && it.key == k }) l.add(BlockItem("ch", k, name.trim()))
            saveList(l)
        }
    }

    fun blockVideo(id: String, title: String) {
        if (id.isBlank()) return
        synchronized(lock) {
            val l = ArrayList(list())
            if (l.none { it.type == "v" && it.key == id }) l.add(BlockItem("v", id, title.trim()))
            saveList(l)
        }
    }

    fun remove(b: BlockItem) {
        synchronized(lock) {
            val l = ArrayList(list())
            l.removeAll { it.type == b.type && it.key == b.key }
            saveList(l)
        }
    }
}

/** Kenh da dang ky (nhap tu Google Takeout, file subscriptions.csv). Khoa "subs". */
data class SubChannel(val name: String, val id: String)

object Subs {
    private const val KEY = "subs"
    private const val MAX = 800

    @Synchronized
    fun load(sp: SharedPreferences): MutableList<SubChannel> {
        val out = ArrayList<SubChannel>()
        try {
            val arr = JSONArray(sp.getString(KEY, null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("i")
                val n = o.optString("n")
                if (id.isNotBlank() && n.isNotBlank()) out.add(SubChannel(n, id))
            }
        } catch (e: Exception) {
        }
        return out
    }

    @Synchronized
    fun merge(sp: SharedPreferences, add: List<SubChannel>): Int {
        val list = load(sp)
        val have = HashSet<String>()
        for (x in list) have.add(x.id)
        var n = 0
        for (s in add) if (have.add(s.id)) { list.add(s); n++ }
        val arr = JSONArray()
        for (s in list.take(MAX)) arr.put(JSONObject().put("i", s.id).put("n", s.name))
        sp.edit().putString(KEY, arr.toString()).apply()
        return n
    }

    /** Bo 1 kenh dang ky (nhap tu Takeout) theo ten. Tra ve true neu co bo. */
    @Synchronized
    fun removeByName(sp: SharedPreferences, name: String): Boolean {
        val list = load(sp)
        val key = TextNorm.norm(name)
        val before = list.size
        list.removeAll { TextNorm.norm(it.name) == key }
        if (list.size == before) return false
        val arr = JSONArray()
        for (s in list) arr.put(JSONObject().put("i", s.id).put("n", s.name))
        sp.edit().putString(KEY, arr.toString()).apply()
        return true
    }

    @Synchronized
    fun clear(sp: SharedPreferences) {
        sp.edit().remove(KEY).apply()
    }
}

/**
 * Goi y ngay trong may khi go (khong can mang):
 *  - bai da nghe + bai yeu thich: go chu dau tung tu cung ra ("ltv" -> "Lac Troi - ..."), khong can go dau;
 *  - cac cum tu da tim.
 */
object LocalSuggest {
    private fun score(q: String, qc: String, toks: List<String>, nt: String, ni: String, nc: String): Int {
        if (nt.isEmpty()) return 0
        if (nt.startsWith(q)) return 100
        val words = nt.split(' ')
        if (toks.all { t -> words.any { w -> w.startsWith(t) } }) return 80
        if (qc.length >= 2 && ni.startsWith(qc)) return 70
        if (nt.contains(q)) return 50
        if (qc.length >= 3 && ni.contains(qc)) return 40
        if (q.length >= 3 && nc.isNotEmpty() && nc.contains(q)) return 30
        return 0
    }

    class Result(val videos: List<SearchHit>, val queries: List<String>)

    fun match(sp: SharedPreferences, favs: List<SearchHit>, raw: String, maxVideos: Int, maxQueries: Int): Result {
        val q = TextNorm.norm(raw)
        if (q.isEmpty()) return Result(emptyList(), emptyList())
        val qc = q.replace(" ", "")
        val toks = q.split(' ').filter { it.isNotEmpty() }

        class Cand(val hit: SearchHit, val score: Int, val weight: Long)
        val cands = ArrayList<Cand>()
        val seen = HashSet<String>()
        for (e in PlayHistory.all()) {
            val s = score(q, qc, toks, e.normTitle(), e.initialsOfTitle(), e.normChannel())
            if (s > 0 && seen.add(e.videoId)) cands.add(Cand(e.toHit(), s, e.total * 1_000_000_000_000L + e.last))
        }
        for (h in favs) {
            if (h.kind != "video" || h.videoId in seen) continue
            val nt = TextNorm.norm(h.title)
            val s = score(q, qc, toks, nt, TextNorm.initials(nt), TextNorm.norm(h.channel))
            if (s > 0 && seen.add(h.videoId)) cands.add(Cand(h, s + 5, 0L)) // bai yeu thich nhich len mot chut
        }
        val vids = cands.sortedWith(compareByDescending<Cand> { it.score }.thenByDescending { it.weight })
            .take(maxVideos).map { it.hit }

        val qs = ArrayList<Pair<String, Int>>()
        for (s in SearchHistory.load(sp)) {
            val ns = TextNorm.norm(s)
            val sc = score(q, qc, toks, ns, TextNorm.initials(ns), "")
            if (sc > 0 && ns != q) qs.add(Pair(s, sc))
        }
        val cnt = QueryStats.all(sp)
        val queries = qs.sortedWith(
            compareByDescending<Pair<String, Int>> { it.second }.thenByDescending { cnt[it.first.lowercase()] ?: 0 }
        ).take(maxQueries).map { it.first }
        return Result(vids, queries)
    }
}

/** Chip "Tim nhanh" tren Trang chu (sua/xoa duoc, khoi phuc mac dinh duoc). Khoa "quick". */
data class Quick(val name: String, val q: String)

object QuickChips {
    private const val KEY = "quick"
    private val DEFAULTS = listOf(
        Quick("Nhạc vàng", "nhạc vàng"),
        Quick("Bolero", "nhạc bolero"),
        Quick("Remix mới", "nhạc remix mới nhất"),
        Quick("Nhạc không lời", "nhạc không lời hòa tấu"),
        Quick("Thiền / ngủ", "nhạc thiền ngủ ngon")
    )

    @Synchronized
    fun load(sp: SharedPreferences): MutableList<Quick> {
        val txt = sp.getString(KEY, null) ?: return ArrayList(DEFAULTS)
        val out = ArrayList<Quick>()
        try {
            val arr = JSONArray(txt)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val n = o.optString("n")
                val q = o.optString("q")
                if (n.isNotBlank() && q.isNotBlank()) out.add(Quick(n, q))
            }
        } catch (e: Exception) {
            return ArrayList(DEFAULTS)
        }
        return out
    }

    @Synchronized
    fun save(sp: SharedPreferences, list: List<Quick>) {
        val arr = JSONArray()
        for (x in list.take(20)) arr.put(JSONObject().put("n", x.name).put("q", x.q))
        sp.edit().putString(KEY, arr.toString()).apply()
    }

    @Synchronized
    fun reset(sp: SharedPreferences) {
        sp.edit().remove(KEY).apply()
    }
}


/** Mot dong trong nhat ky bai da phat. slots = so lan phat theo khung gio (sang, chieu, toi, khuya). */
class LogEntry(
    val videoId: String,
    var title: String,
    var channel: String,
    var durationSec: Int,
    var plays: Int,
    var last: Long,
    val slots: IntArray = IntArray(4)
) {
    fun toHit(): SearchHit = SearchHit(videoId, title, channel, durationSec)
}

/**
 * Nhat ky TAT CA bai da phat (ke ca bai tu phat khi hang doi trong): bai nao phat qua 5 giay thi duoc luu,
 * moi bai chi 1 dong, bai vua nghe nam tren cung. Luu tren TV (filesDir/play_log.json), toi da 1000 bai.
 * Dong thoi nho khung gio nghe de goi y theo thoi quen.
 */
object PlayLog {
    private const val MAX = 1000
    private val lock = Any()
    private val list = ArrayList<LogEntry>()   // moi nhat o dau
    private var file: File? = null
    private var loaded = false

    /** Nap lai tu file (sau khi doi profile). */
    fun reload(ctx: Context) {
        synchronized(lock) { loaded = false; list.clear() }
        init(ctx)
    }

    fun init(ctx: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val f = File(ctx.filesDir, "play_log.json")
            file = f
            try {
                if (f.exists()) {
                    val arr = JSONArray(f.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("i")
                        if (id.isBlank()) continue
                        val sl = IntArray(4)
                        val sa = o.optJSONArray("s")
                        if (sa != null) for (k in 0 until minOf(4, sa.length())) sl[k] = sa.optInt(k, 0)
                        list.add(LogEntry(id, o.optString("t"), o.optString("c"), o.optInt("d", 0), o.optInt("p", 1), o.optLong("l", 0L), sl))
                    }
                    list.sortByDescending { it.last }
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun saveLocked() {
        val f = file ?: return
        try {
            val arr = JSONArray()
            for (e in list) {
                val sa = JSONArray()
                for (v in e.slots) sa.put(v)
                arr.put(
                    JSONObject().put("i", e.videoId).put("t", e.title).put("c", e.channel)
                        .put("d", e.durationSec).put("p", e.plays).put("l", e.last).put("s", sa)
                )
            }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (e: Exception) {
        }
    }

    fun record(videoId: String, title: String, channel: String, durationSec: Int) {
        if (videoId.isBlank() || title.isBlank()) return
        synchronized(lock) {
            val i = list.indexOfFirst { it.videoId == videoId }
            val e = if (i >= 0) list.removeAt(i) else LogEntry(videoId, title, channel, durationSec, 0, 0L)
            e.plays += 1
            e.last = System.currentTimeMillis()
            e.slots[TimeHabits.slot()] += 1
            if (!title.startsWith("YouTube · ")) e.title = title
            if (channel.isNotBlank()) e.channel = channel
            if (durationSec > 0) e.durationSec = durationSec
            list.add(0, e)
            while (list.size > MAX) list.removeAt(list.size - 1)
            saveLocked()
        }
        CloudSync.touch()
    }

    fun size(): Int = synchronized(lock) { list.size }

    /** Them toi da [max] bai tu lich su YouTube vao cuoi "Da phat"; bai da co giu nguyen. */
    fun addOlder(hits: List<SearchHit>, max: Int) {
        var n = 0
        synchronized(lock) {
            val have = list.mapTo(HashSet()) { it.videoId }
            var t = list.lastOrNull()?.last ?: System.currentTimeMillis()
            for (h in hits) {
                if (n >= max || list.size >= MAX) break
                if (!have.add(h.videoId)) continue
                t -= 1000
                list.add(LogEntry(h.videoId, h.title, h.channel, h.durationSec, 1, t))
                n++
            }
            if (n > 0) saveLocked()
        }
        if (n > 0) CloudSync.touch()
    }

    /** Tat ca bai da phat, bai vua nghe truoc. */
    fun all(): List<LogEntry> = synchronized(lock) { ArrayList(list) }

    /** Bai hay nghe vao khung gio [slot] (tu [minPlays] lan tro len), bo cac id trong [skip]. */
    fun topForSlot(slot: Int, minPlays: Int, n: Int, skip: Set<String>): List<LogEntry> = synchronized(lock) {
        list.filter { it.slots[slot] >= minPlays && it.videoId !in skip }
            .sortedWith(compareByDescending<LogEntry> { it.slots[slot] }.thenByDescending { it.last })
            .take(n)
    }

    fun clear() {
        synchronized(lock) {
            list.clear()
            saveLocked()
        }
        CloudSync.noteLogClear()
    }

    /** Cho Dong bo: moi bai da phat (n = so lan phat, s = so lan phat theo 4 khung gio). */
    fun syncExport(): List<SyncCore.HE> = synchronized(lock) {
        list.map { SyncCore.HE(it.videoId, it.title, it.channel, it.durationSec, it.plays, 0, it.last, it.slots.copyOf()) }
    }

    /** Cho Dong bo: thay toan bo nhat ky bang danh sach da gop. Bai chua co khung gio (tu TV Samsung) thi lay gio nghe cuoi. */
    fun syncReplace(items: List<SyncCore.HE>) {
        synchronized(lock) {
            list.clear()
            for (e in items) {
                val sl = e.s?.copyOf() ?: IntArray(4).also { if (e.l > 0) it[TimeHabits.slotAt(e.l)] = 1 }
                list.add(LogEntry(e.i, e.t, e.c, e.d, maxOf(1, e.n), e.l, sl))
            }
            list.sortByDescending { it.last }
            while (list.size > MAX) list.removeAt(list.size - 1)
            saveLocked()
        }
    }
}

/** Goi y thong minh theo thoi quen, hien khi bam vao o tim kiem luc o con trong. */
object Habits {
    fun slotName(): String = when (TimeHabits.slot()) {
        0 -> "buổi sáng"
        1 -> "buổi chiều"
        2 -> "buổi tối"
        else -> "khuya"
    }

    /** Chip Tim nhanh duoc day len theo khung gio hien tai (nghe/tim tu 2 lan tro len trong khung gio nay). */
    fun quickForNow(sp: SharedPreferences): List<Quick> {
        val (ord, promoted) = TimeHabits.order(sp, QuickChips.load(sp))
        return ord.filter { it.name in promoted }
    }

    /** Bai hay nghe vao khung gio hien tai. */
    fun songsForNow(n: Int, skip: Set<String>): List<SearchHit> =
        PlayLog.topForSlot(TimeHabits.slot(), 2, n, skip).map { it.toHit() }
}
