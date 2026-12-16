package vn.savify.karaoke

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/**
 * Loi GOP du lieu dong bo giua cac TV (Android + Tizen). Khong phu thuoc Android (chi dung org.json) de kiem thu duoc.
 * Hai app dung CHUNG dinh dang v2 va CUNG thuat toan nay (ban Tizen: js/sync.js), nen dung chung 1 ma la thay chung du lieu.
 *
 * Dinh dang v2 (cot data cua bang sync_rooms):
 *  { v:2, t, c:{ favs:{ts,d:[{id,t,c,d}]}, favpl:{ts,d:[{i,n,p,c,th,ts,h,it:[{id,t,c,d}]}]}, chs:{ts,d:[{n,i,v,a,s}]} },
 *    hch, hcp, rm:{"h:<id>":ms,"p:<id>":ms}, hist:[{i,t,c,d,n,m,l,s?}], played:[{i,t,c,d,n,l,s?}] }
 *  - favs / favpl / chs: moi nhom la 1 danh sach, ban nao sua SAU CUNG (ts lon hon) thang. Lan dau nhap ma thi GOP (hop) hai ben.
 *    chs = kenh dang ky: i = ma kenh UC..., v = ma 1 video cua kenh (mot trong hai co the rong), a = anh dai dien, s = so nguoi theo doi.
 *  - hist (Nghe gan day) / played (Da phat): tron theo tung bai: n lon nhat, l (lan nghe cuoi) lon nhat, s tung khung gio lon nhat.
 *    n = TONG so lan nghe (da gom ca phan nhap tu Google Takeout), m = phan nhap tu Takeout (chi Android tao ra).
 *  - hch / hcp = thoi diem xoa het Lich su / Da phat; rm = bia mo khi xoa 1 bai: bai nao nghe truoc moc do se bi bo o moi TV.
 */
object SyncCore {
    val COLLS = listOf("favs", "favpl", "chs", "kfavs", "pins")
    val CAP = mapOf("favs" to 300, "favpl" to 300, "chs" to 800, "kfavs" to 300, "pins" to 30)
    const val HIST_CLOUD = 1500
    const val PLAYED_CLOUD = 600
    const val KHIST_CLOUD = 600   // lich su "bai hay hat" rieng cua che do KARAOKE
    const val RM_TTL = 120L * 86400000L

    /** Mot bai trong lich su (hist) hoac Da phat (played). */
    class HE(
        val i: String, var t: String, var c: String, var d: Int,
        var n: Int, var m: Int, var l: Long, var s: IntArray?
    )

    class Coll(val ts: Long, val d: List<JSONObject>)

    class Blob(
        val c: Map<String, Coll>, val hch: Long, val hcp: Long,
        val rm: Map<String, Long>, val hist: List<HE>, val played: List<HE>,
        val khist: List<HE> = emptyList(), val hck: Long = 0L
    )

    class Plan {
        var push = false
        val apply = HashSet<String>()
        var hist = false
        var played = false
        var khist = false
        var pulled = false
        var histLocal: List<HE> = emptyList()
        var playedLocal: List<HE> = emptyList()
        var khistLocal: List<HE> = emptyList()
    }

    class Merged(val blob: Blob, val plan: Plan)

    // ------------------------------------------------------------------ Chuan hoa tung muc (cung mot dang o ca 2 ben)

    private val MARKS = Regex("\\p{M}+")
    private val NONALNUM = Regex("[^a-z0-9]+")
    private val UC_RE = Regex("^UC[A-Za-z0-9_-]{22}$")

    /** Giong TextNorm.norm: bo dau tieng Viet, chu thuong, chi con chu + so cach nhau 1 dau cach. */
    fun nkey(s: String): String {
        val d = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace('đ', 'd')
        return NONALNUM.replace(d, " ").trim()
    }

    private fun str(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k, "")
    private fun lng(o: JSONObject, k: String): Long = if (o.isNull(k)) 0L else maxOf(0L, o.optLong(k, 0L))
    private fun int(o: JSONObject, k: String): Int = if (o.isNull(k)) 0 else maxOf(0, o.optInt(k, 0))

    fun normFav(o: JSONObject): JSONObject? {
        val id = str(o, "id")
        if (id.isBlank()) return null
        return JSONObject().put("id", id).put("t", str(o, "t")).put("c", str(o, "c")).put("d", int(o, "d"))
    }

    fun normPl(o: JSONObject): JSONObject? {
        val i = str(o, "i")
        if (i.isBlank()) return null
        val it = JSONArray()
        val src = o.optJSONArray("it")
        if (src != null) for (k in 0 until src.length()) {
            val x = src.optJSONObject(k) ?: continue
            val id = str(x, "id")
            if (id.isBlank()) continue
            it.put(JSONObject().put("id", id).put("t", str(x, "t")).put("c", str(x, "c")).put("d", int(x, "d")))
        }
        val p = str(o, "p")
        if (p.isEmpty() && it.length() == 0) return null
        val c = int(o, "c")
        return JSONObject().put("i", i).put("n", str(o, "n")).put("p", p).put("c", if (c > 0) c else it.length())
            .put("th", str(o, "th")).put("ts", lng(o, "ts")).put("h", str(o, "h")).put("it", it)
    }

    fun normCh(o: JSONObject): JSONObject? {
        val n = str(o, "n")
        var i = str(o, "i")
        val v = str(o, "v")
        if (n.isBlank() && i.isBlank() && v.isBlank()) return null
        if (i.isNotEmpty() && !UC_RE.matches(i)) i = ""
        return JSONObject().put("n", n).put("i", i).put("v", v).put("a", str(o, "a")).put("s", str(o, "s"))
    }

    fun norm(k: String, o: JSONObject): JSONObject? = when (k) {
        "favs", "kfavs" -> normFav(o)
        "favpl" -> normPl(o)
        else -> normCh(o)
    }

    fun normList(k: String, a: JSONArray?): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        if (a != null) for (x in 0 until a.length()) {
            val o = a.optJSONObject(x) ?: continue
            val n = norm(k, o) ?: continue
            out.add(n)
        }
        return out
    }

    fun keyOf(k: String, o: JSONObject): String = when (k) {
        "favs", "kfavs" -> str(o, "id")
        "favpl" -> if (str(o, "p").isNotEmpty()) "p:" + str(o, "p") else "i:" + str(o, "i")
        else -> nkey(str(o, "n")).ifEmpty { str(o, "i").ifEmpty { str(o, "v") } }
    }

    fun fingerprint(list: List<JSONObject>): String {
        val s = StringBuilder()
        for (o in list) s.append(o.toString()).append('\n')
        val t = s.toString()
        return t.hashCode().toString() + ":" + t.length
    }

    // ------------------------------------------------------------------ Doc / ghi ban (blob) <-> JSON

    private fun slotsOf(a: JSONArray?): IntArray? =
        if (a != null && a.length() == 4) IntArray(4) { maxOf(0, a.optInt(it, 0)) } else null

    fun heOf(o: JSONObject, played: Boolean): HE? {
        val i = str(o, "i")
        if (i.isBlank()) return null
        var n = int(o, "n")
        if (played && n <= 0) n = 1
        return HE(i, str(o, "t"), str(o, "c"), int(o, "d"), n, if (played) 0 else int(o, "m"), lng(o, "l"), slotsOf(o.optJSONArray("s")))
    }

    fun heJson(e: HE, played: Boolean): JSONObject {
        val o = JSONObject().put("i", e.i).put("t", e.t).put("c", e.c).put("d", e.d).put("n", e.n)
        if (!played) o.put("m", e.m)
        o.put("l", e.l)
        e.s?.let { s -> o.put("s", JSONArray().put(s[0]).put(s[1]).put(s[2]).put(s[3])) }
        return o
    }

    /** Doc ban tren may chu. Khong phai v2 (hoac rong) -> null = coi nhu may chu chua co du lieu. */
    fun parse(j: JSONObject?): Blob? {
        if (j == null || j.optInt("v", 0) != 2) return null
        val cj = j.optJSONObject("c") ?: return null
        val c = HashMap<String, Coll>()
        for (k in COLLS) {
            val x = cj.optJSONObject(k) ?: continue
            c[k] = Coll(lng(x, "ts"), normList(k, x.optJSONArray("d")))
        }
        val rm = HashMap<String, Long>()
        j.optJSONObject("rm")?.let { r ->
            val it = r.keys()
            while (it.hasNext()) { val key = it.next(); rm[key] = lng(r, key) }
        }
        fun heList(a: JSONArray?, played: Boolean): List<HE> {
            val out = ArrayList<HE>()
            if (a != null) for (x in 0 until a.length()) { val o = a.optJSONObject(x) ?: continue; heOf(o, played)?.let { out.add(it) } }
            return out
        }
        return Blob(c, lng(j, "hch"), lng(j, "hcp"), rm, heList(j.optJSONArray("hist"), false), heList(j.optJSONArray("played"), true),
            heList(j.optJSONArray("kh"), false), lng(j, "hck"))
    }

    fun toJson(b: Blob, now: Long): JSONObject {
        val c = JSONObject()
        for (k in COLLS) {
            val x = b.c[k] ?: continue
            val d = JSONArray()
            for (o in x.d) d.put(o)
            c.put(k, JSONObject().put("ts", x.ts).put("d", d))
        }
        val rm = JSONObject()
        for ((k, v) in b.rm) rm.put(k, v)
        val h = JSONArray(); for (e in b.hist) h.put(heJson(e, false))
        val p = JSONArray(); for (e in b.played) p.put(heJson(e, true))
        val kh = JSONArray(); for (e in b.khist) kh.put(heJson(e, false))
        return JSONObject().put("v", 2).put("t", now).put("c", c).put("hch", b.hch).put("hcp", b.hcp)
            .put("rm", rm).put("hist", h).put("played", p).put("kh", kh).put("hck", b.hck)
    }

    // ------------------------------------------------------------------ Gop

    private fun copy(o: JSONObject): JSONObject = JSONObject(o.toString())

    private fun blank(o: JSONObject, f: String): Boolean {
        if (!o.has(f) || o.isNull(f)) return true
        val v = o.opt(f)
        return when (v) {
            is String -> v.isEmpty()
            is Number -> v.toDouble() == 0.0
            else -> false
        }
    }

    /** Hop 2 danh sach (local truoc), muc trung khoa thi dien not cac o con trong. */
    fun unionList(k: String, a: List<JSONObject>, b: List<JSONObject>): List<JSONObject> {
        val seen = HashMap<String, JSONObject>()
        val out = ArrayList<JSONObject>()
        for (e in a + b) {
            val key = keyOf(k, e)
            if (key.isEmpty()) continue
            val x = seen[key]
            if (x == null) { val c = copy(e); seen[key] = c; out.add(c); continue }
            val it = e.keys()
            while (it.hasNext()) {
                val f = it.next()
                if (e.opt(f) is JSONArray) continue
                if (blank(x, f) && !blank(e, f)) x.put(f, e.opt(f))
            }
        }
        return out
    }

    /** Ban local thang: giu danh sach local, nhung bo sung thong tin (ma kenh, avatar...) ma ban kia co. */
    fun enrich(k: String, ld: List<JSONObject>, rd: List<JSONObject>): List<JSONObject> {
        if (k != "chs") return ld
        val by = HashMap<String, JSONObject>()
        for (e in rd) { val key = keyOf(k, e); if (key.isNotEmpty()) by[key] = e }
        return ld.map { e ->
            val o = copy(e)
            val r = by[keyOf(k, e)]
            if (r != null) {
                val it = r.keys()
                while (it.hasNext()) { val f = it.next(); if (blank(o, f) && !blank(r, f)) o.put(f, r.opt(f)) }
            }
            o
        }
    }

    private fun good(t: String) = t.isNotEmpty() && !t.startsWith("YouTube · ")

    private fun mergeEntry(x: HE, y: HE): HE {
        val nw = if (x.l >= y.l) x else y
        val old = if (nw === x) y else x
        val t = if (good(nw.t)) nw.t else if (good(old.t)) old.t else nw.t.ifEmpty { old.t }
        val s = if (x.s != null && y.s != null) IntArray(4) { maxOf(x.s!![it], y.s!![it]) } else (x.s ?: y.s)
        return HE(nw.i, t, nw.c.ifEmpty { old.c }, if (nw.d != 0) nw.d else old.d, maxOf(x.n, y.n), maxOf(x.m, y.m), maxOf(x.l, y.l), s)
    }

    private fun alive(e: HE, hc: Long, rm: Map<String, Long>, pre: String): Boolean {
        if (hc > 0 && e.l <= hc) return false
        val r = rm[pre + e.i] ?: 0L
        return !(r > 0 && e.l <= r)
    }

    /** Gop theo tung bai, bo bai da xoa. Tra ve danh sach DAY DU, da xep (nghe nhieu / moi nhat truoc). */
    fun mergeList(a: List<HE>, b: List<HE>, pre: String, hc: Long, rm: Map<String, Long>, byCount: Boolean): List<HE> {
        val map = LinkedHashMap<String, HE>()
        for (e in a + b) {
            if (!alive(e, hc, rm, pre)) continue
            val x = map[e.i]
            map[e.i] = if (x == null) e else mergeEntry(x, e)
        }
        return map.values.sortedWith(Comparator { x, y ->
            if (byCount) {
                val kx = if (x.n >= 2) 1 else 0
                val ky = if (y.n >= 2) 1 else 0
                if (kx != ky) return@Comparator ky - kx
            }
            if (x.l != y.l) return@Comparator if (y.l > x.l) 1 else -1
            x.i.compareTo(y.i)
        })
    }

    fun sameList(a: List<HE>, b: List<HE>): Boolean {
        if (a.size != b.size) return false
        val m = HashMap<String, HE>()
        for (e in a) m[e.i] = e
        for (e in b) {
            val x = m[e.i] ?: return false
            if (x.n != e.n || x.m != e.m || x.l != e.l) return false
        }
        return true
    }

    private fun sameRm(a: Map<String, Long>, b: Map<String, Long>): Boolean {
        if (a.size != b.size) return false
        for ((k, v) in a) if ((b[k] ?: -1L) != v) return false
        return true
    }

    private fun sameJson(a: List<JSONObject>, b: List<JSONObject>): Boolean = fingerprint(a) == fingerprint(b)

    /** Gop ban local [l] voi ban may chu [r] (co the null). first = lan dau nhap ma. */
    fun merge(l: Blob, r: Blob?, first: Boolean, now: Long): Merged {
        val plan = Plan()
        val rm = HashMap<String, Long>()
        for (src in listOf(l.rm, r?.rm ?: emptyMap())) for ((k, v) in src) {
            if (v > 0 && now - v < RM_TTL) rm[k] = maxOf(rm[k] ?: 0L, v)
        }
        val hch = maxOf(l.hch, r?.hch ?: 0L)
        val hcp = maxOf(l.hcp, r?.hcp ?: 0L)
        val hck = maxOf(l.hck, r?.hck ?: 0L)
        val c = HashMap<String, Coll>()
        for (k in COLLS) {
            val lc = l.c[k] ?: Coll(0L, emptyList())
            val rc = r?.c?.get(k)
            if (rc == null) {
                c[k] = Coll(if (lc.ts > 0) lc.ts else now, lc.d); plan.push = true
            } else if (first) {
                val u = unionList(k, lc.d, rc.d)
                c[k] = Coll(now, u); plan.push = true
                if (!sameJson(u, lc.d)) plan.apply.add(k)
            } else if (rc.ts > lc.ts) {
                c[k] = rc
                if (!sameJson(rc.d, lc.d)) plan.apply.add(k)
            } else if (lc.ts > rc.ts) {
                c[k] = Coll(lc.ts, enrich(k, lc.d, rc.d)); plan.push = true
            } else {
                c[k] = rc
            }
        }
        val rh = r?.hist ?: emptyList()
        val rp = r?.played ?: emptyList()
        val hAll = mergeList(l.hist, rh, "h:", hch, rm, true)
        val pAll = mergeList(l.played, rp, "p:", hcp, rm, false)
        val mh = hAll.take(HIST_CLOUD)
        val mp = pAll.take(PLAYED_CLOUD)
        val rkh = r?.khist ?: emptyList()
        val kAll = mergeList(l.khist, rkh, "k:", hck, rm, true)
        val mk = kAll.take(KHIST_CLOUD)
        if (r == null || !sameList(mh, rh) || !sameList(mp, rp) || hch != r.hch || hcp != r.hcp || !sameRm(rm, r.rm) ||
            !sameList(mk, rkh) || hck != r.hck) plan.push = true
        // Ban local giu toi da LOCAL_MAX bai (Android giu nhieu hon cloud vi con lich su nhap tu Takeout)
        plan.histLocal = hAll.take(HIST_LOCAL_MAX)
        plan.playedLocal = pAll.take(PLAYED_LOCAL_MAX)
        plan.hist = !sameList(plan.histLocal, l.hist)
        plan.played = !sameList(plan.playedLocal, l.played)
        plan.khistLocal = kAll.take(KHIST_LOCAL_MAX)
        plan.khist = !sameList(plan.khistLocal, l.khist)
        plan.pulled = plan.hist || plan.played || plan.khist || plan.apply.isNotEmpty()
        return Merged(Blob(c, hch, hcp, rm, mh, mp, mk, hck), plan)
    }

    const val HIST_LOCAL_MAX = 3000     // = PlayHistory.MAX
    const val PLAYED_LOCAL_MAX = 1000   // = PlayLog.MAX
    const val KHIST_LOCAL_MAX = 600     // = KData.HIST_MAX
}
