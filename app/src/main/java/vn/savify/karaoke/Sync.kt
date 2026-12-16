package vn.savify.karaoke

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Dong bo Yeu thich (video, danh sach phat), Kenh dang ky va Lich su (Nghe gan day + Da phat) giua cac TV (Android + Tizen)
 * bang "ma dong bo". Du lieu nam trong bang Supabase sync_rooms; app chi goi cac ham RPC trong supabase_sync.sql
 * (1 file SQL dung chung voi app Tizen: dong bo sync_*, ho so acct_*, doi ma sync_rename_code). Cach gop du lieu nam o SyncCore (dung chung dinh dang + thuat toan voi app Tizen).
 * Ma: app tu tao 8 ky tu, hoac nguoi dung tu dat 6-20 ky tu chu/so (khong dau).
 */
open class SyncException(msg: String) : Exception(msg)

/** Ma dong bo vua bi TV khac doi sang ma moi (may chu tu choi ghi vao ma cu): chay lai de tu chuyen sang ma moi. */
class CodeMovedException : SyncException("Mã vừa được đổi sang mã mới, đang chuyển")

class SyncResult(val pulled: Boolean, val pushed: Boolean)

object CloudSync {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // ma app tu tao: bo ky tu de nham I O 0 1
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()

    const val KEY_CODE = "synccode"
    private const val K_TS = "cs_ts"       // thoi diem sua tung nhom (ms)
    private const val K_HASH = "cs_hash"   // dau van tay du lieu tung nhom o lan dong bo truoc -> biet nhom nao da bi sua
    private const val K_HCH = "cs_hch"     // thoi diem xoa het lich su nghe
    private const val K_HCP = "cs_hcp"     // thoi diem xoa het nhat ky Da phat
    private const val K_RM = "cs_rm"
    private const val K_HCK = "cs_hck"     // thoi diem xoa het lich su karaoke (che do KARAOKE rieng)

    val configured: Boolean get() = SyncConfig.URL.startsWith("http") && SyncConfig.ANON_KEY.isNotBlank()

    // ------------------------------------------------------------------ Ma
    fun newCode(): String {
        val r = SecureRandom()
        return String(CharArray(8) { ALPHABET[r.nextInt(ALPHABET.length)] })
    }

    /** Chuan hoa ma nguoi dung go: bo dau gach/khoang trang, viet hoa. Phai la 6-20 chu cai A-Z / so, sai -> null. */
    fun cleanCode(raw: String): String? {
        val c = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return if (c.length in 6..20) c else null
    }

    fun pretty(code: String) = if (code.length == 8) code.take(4) + "-" + code.drop(4) else code

    // ------------------------------------------------------------------ Mang
    private fun rpc(fn: String, body: JSONObject): String {
        if (!configured) throw SyncException("Chưa cấu hình Supabase (SyncConfig.kt)")
        val b = Request.Builder()
            .url(SyncConfig.URL.trimEnd('/').removeSuffix("/rest/v1") + "/rest/v1/rpc/" + fn)
            .header("apikey", SyncConfig.ANON_KEY)
        // Khoa kieu moi (sb_publishable_...) khong phai JWT thi chi gui o apikey
        if (SyncConfig.ANON_KEY.startsWith("eyJ")) b.header("Authorization", "Bearer " + SyncConfig.ANON_KEY)
        val req = b.post(body.toString().toRequestBody(JSON)).build()
        try {
            http.newCall(req).execute().use { r ->
                val t = r.body?.string() ?: ""
                if (!r.isSuccessful) {
                    if (r.code == 400 && t.contains("code moved")) throw CodeMovedException()
                    throw SyncException(
                        when (r.code) {
                            404 -> "Chưa chạy supabase_sync.sql trên Supabase"
                            401, 403 -> "Sai khóa Supabase (ANON KEY)"
                            400 -> "Dữ liệu bị từ chối (chạy lại supabase_sync.sql bản mới?)"
                            else -> "Máy chủ báo lỗi ${r.code}"
                        }
                    )
                }
                return t
            }
        } catch (e: SyncException) {
            throw e
        } catch (e: Exception) {
            throw SyncException("Không kết nối được mạng")
        }
    }

    /** Doc tho 1 ma tren may chu: null = chua co; {"moved_to": ma moi} = ma nay da duoc doi sang ma khac. */
    private fun rawGet(code: String): JSONObject? {
        val t = rpc("sync_get", JSONObject().put("p_code", code)).trim()
        if (t.isEmpty() || t == "null") return null
        return try { JSONObject(t) } catch (e: Exception) { throw SyncException("Dữ liệu đồng bộ bị lỗi") }
    }

    /** Ma moi neu [j] chi la ban chuyen huong cua 1 ma da doi; null = du lieu that (hoac chua co). */
    private fun movedTo(j: JSONObject?): String? {
        if (j == null || j.length() != 1 || !j.has("moved_to")) return null
        return cleanCode(j.optString("moved_to", ""))
    }

    /** Doc 1 ma, tu di theo ma moi neu ma da doi. Tra ve (ma THAT, du lieu; null = ma chua co du lieu). Khong bao gio tra ve ban chuyen huong. */
    private fun fetch(code: String): Pair<String, JSONObject?> {
        var c = code
        var j = rawGet(c)
        var hops = 0
        while (true) {
            val mv = movedTo(j) ?: break
            if (mv == c || ++hops > 4) throw SyncException("Mã này bị chuyển nhiều lần, hãy thử lại sau")
            c = mv
            j = rawGet(c)
        }
        return c to j
    }

    /** Doc du lieu cua ma (da di theo ma moi); null = ma chua ton tai. */
    fun get(code: String): JSONObject? = fetch(code).second

    /** Ma da co nguoi dung (co du lieu, hoac la ma cu da doi sang ma khac). */
    private fun taken(code: String): Boolean {
        val (real, d) = fetch(code)
        return real != code || d != null
    }

    fun put(code: String, data: JSONObject) {
        rpc("sync_put", JSONObject().put("p_code", code).put("p_data", data))
    }

    /** Ma cu da duoc doi sang ma khac -> ma moi; null = khong phai ma da doi. */
    fun resolve(code: String): String? = fetch(code).first.takeIf { it != code }

    /** Neu ma dang dung da bi TV khac doi: chuyen sang ma moi (luu lai) roi tra ve ma hien tai. */
    private fun followCode(p: SharedPreferences, code: String): String {
        val real = fetch(code).first
        if (real != code) { p.edit().putString(KEY_CODE, real).commit(); onCodeChanged?.invoke(real) }
        return real
    }

    // ------------------------------------------------------------------ Tinh trang + lap lich
    @Volatile private var sp: SharedPreferences? = null
    private var scope: CoroutineScope? = null
    private var loopJob: Job? = null
    private var pushJob: Job? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val runLock = Any()
    private val modAt = ConcurrentHashMap<String, Long>()
    @Volatile private var lastApplyAt = 0L

    /** Goi sau khi du lieu TV nay bi thay doi boi dong bo (de ve lai man hinh). Chay o luong nen. */
    @Volatile var onApplied: (() -> Unit)? = null
    /** Goi (o luong nen) khi TV khac doi ma khoi phuc va TV nay tu chuyen sang ma moi. Tham so = ma moi. */
    @Volatile var onCodeChanged: ((String) -> Unit)? = null
    @Volatile var lastOkAt = 0L
    @Volatile var lastError = ""

    private val COLL_OF = mapOf("favs" to "favs", "favpl" to "favpl", "favch" to "chs", "subs" to "chs", "kfavs" to "kfavs", "khist" to "khist", "pins" to "pins")

    fun code(): String? = sp?.getString(KEY_CODE, null)?.let { cleanCode(it) }

    private fun enabled() = configured && code() != null

    /** Goi khi mo app (co Core): gan kho cai dat + bat vong dong bo nen. An toan khi goi lai. */
    fun attach(prefs: SharedPreferences, sc: CoroutineScope) {
        detach()
        sp = prefs
        scope = sc
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            val c = COLL_OF[key ?: ""]
            if (c != null && System.currentTimeMillis() - lastApplyAt >= 2500) { // bo qua thay doi do chinh dong bo ghi
                modAt.putIfAbsent(c, System.currentTimeMillis())
                touch()
            }
        }
        listener = l
        prefs.registerOnSharedPreferenceChangeListener(l)
        startLoop()
    }

    fun detach() {
        loopJob?.cancel(); pushJob?.cancel()
        loopJob = null; pushJob = null
        listener?.let { l -> sp?.unregisterOnSharedPreferenceChangeListener(l) }
        listener = null
    }

    /** Chu ky tu dong dong bo (giay): mac dinh 60, doi trong Cai dat. Doc moi vong nen doi xong la ap dung. */
    const val KEY_SYNC_SEC = "syncSec"
    const val DEFAULT_SYNC_SEC = 60
    fun intervalSec(): Int = (sp?.getInt(KEY_SYNC_SEC, DEFAULT_SYNC_SEC) ?: DEFAULT_SYNC_SEC).coerceIn(15, 3600)

    /** Vong nen: dong bo sau 3 giay roi cu [intervalSec] giay 1 lan (de TV kia cap nhat thi TV nay thay). */
    fun startLoop() {
        loopJob?.cancel()
        val sc = scope ?: return
        if (!enabled()) return
        loopJob = sc.launch(Dispatchers.IO) {
            delay(3000)
            while (isActive) {
                try { syncNow() } catch (e: Exception) { }
                delay(intervalSec() * 1000L)
            }
        }
    }

    /** Dang doi profile (xoa / nap lai du lieu): huy lich day len dang cho va bo moc "vua sua" de du lieu rong tam thoi khong bi coi la ban moi nhat. */
    fun quiet() {
        lastApplyAt = System.currentTimeMillis()
        modAt.clear()
        pushJob?.cancel(); pushJob = null
    }

    fun stopLoop() { loopJob?.cancel(); loopJob = null; pushJob?.cancel(); pushJob = null }

    /** Du lieu vua doi -> hen day len sau 8 giay (gom nhieu thay doi lien tiep). */
    fun touch() {
        val sc = scope ?: return
        if (!enabled()) return
        pushJob?.cancel()
        pushJob = sc.launch(Dispatchers.IO) {
            delay(8000)
            try { syncNow() } catch (e: Exception) { }
        }
    }

    fun noteHistClear() { sp?.edit()?.putLong(K_HCH, System.currentTimeMillis())?.commit(); touch() }
    fun noteLogClear() { sp?.edit()?.putLong(K_HCP, System.currentTimeMillis())?.commit(); touch() }
    /** Che do KARAOKE vua xoa het lich su hat (KData.clearHist da ghi moc K_HCK) -> day len. */
    fun noteKClear() { touch() }

    // ------------------------------------------------------------------ Doc du lieu cua TV nay
    private fun arr(s: String?): JSONArray = try { JSONArray(s ?: "[]") } catch (e: Exception) { JSONArray() }

    /** Danh sach cua 1 nhom o dang chung. Kenh dang ky (chs) = Kenh yeu thich "favch" + Kenh nhap tu Takeout "subs", gop theo ten. */
    private fun readLocal(p: SharedPreferences, k: String): List<JSONObject> {
        val a: JSONArray
        if (k == "chs") {
            val by = LinkedHashMap<String, JSONObject>()
            val fc = arr(p.getString("favch", null))
            for (x in 0 until fc.length()) {
                val o = fc.optJSONObject(x) ?: continue
                val n = o.optString("n")
                val v = o.optString("v")
                if (n.isBlank() || v.isBlank()) continue
                val key = SyncCore.nkey(n)
                if (!by.containsKey(key)) by[key] = JSONObject().put("n", n).put("i", "").put("v", v).put("a", "").put("s", "")
            }
            val sb = arr(p.getString("subs", null))
            for (x in 0 until sb.length()) {
                val o = sb.optJSONObject(x) ?: continue
                val n = o.optString("n")
                val id = o.optString("i")
                if (n.isBlank() || id.isBlank()) continue
                val key = SyncCore.nkey(n)
                val ex = by[key]
                if (ex != null) ex.put("i", id) else by[key] = JSONObject().put("n", n).put("i", id).put("v", "").put("a", "").put("s", "")
            }
            a = JSONArray()
            for (o in by.values) a.put(o)
        } else {
            a = arr(p.getString(k, null))
        }
        return SyncCore.unionList(k, SyncCore.normList(k, a), emptyList())   // chuan hoa + bo trung
    }

    private fun readMap(p: SharedPreferences, key: String): JSONObject =
        try { JSONObject(p.getString(key, null) ?: "{}") } catch (e: Exception) { JSONObject() }

    /** Anh chup du lieu TV nay. Nhom nao da bi sua ke tu lan dong bo truoc thi danh dau thoi diem sua. */
    private fun localBlob(p: SharedPreferences, now: Long): SyncCore.Blob {
        val ts = readMap(p, K_TS)
        val hashes = readMap(p, K_HASH)
        val c = HashMap<String, SyncCore.Coll>()
        for (k in SyncCore.COLLS) {
            val d = readLocal(p, k)
            val h = SyncCore.fingerprint(d)
            var t = ts.optLong(k, 0L)
            if (!hashes.has(k)) {
                hashes.put(k, h)   // lan dau tren ban app nay: ghi nho, chua tinh la da sua
            } else if (hashes.optString(k) != h) {
                t = minOf(modAt.remove(k) ?: now, now)
                ts.put(k, t)
                hashes.put(k, h)
            } else modAt.remove(k)
            c[k] = SyncCore.Coll(t, d)
        }
        p.edit().putString(K_TS, ts.toString()).putString(K_HASH, hashes.toString()).commit()
        val rm = HashMap<String, Long>()
        val rj = readMap(p, K_RM)
        val it = rj.keys()
        while (it.hasNext()) { val key = it.next(); rm[key] = rj.optLong(key, 0L) }
        return SyncCore.Blob(c, p.getLong(K_HCH, 0L), p.getLong(K_HCP, 0L), rm, PlayHistory.syncExport(), PlayLog.syncExport(),
            KData.syncExport(p), p.getLong(K_HCK, 0L))
    }

    // ------------------------------------------------------------------ Ghi du lieu da gop vao TV nay
    private fun toArr(list: List<JSONObject>, max: Int): JSONArray {
        val a = JSONArray()
        for (o in list.take(max)) a.put(o)
        return a
    }

    private fun apply(p: SharedPreferences, blob: SyncCore.Blob, plan: SyncCore.Plan) {
        lastApplyAt = System.currentTimeMillis()
        val e = p.edit()
        for (k in plan.apply) {
            val d = blob.c[k]?.d ?: continue
            when (k) {
                "favs" -> e.putString("favs", toArr(d, 300).toString())
                "favpl" -> e.putString("favpl", toArr(d, 300).toString())
                "kfavs" -> e.putString("kfavs", toArr(d, 300).toString())
                "pins" -> e.putString("pins", toArr(d, 30).toString())
                "chs" -> {
                    val favch = JSONArray()
                    val subs = JSONArray()
                    for (o in d) {
                        val n = o.optString("n")
                        val i = o.optString("i")
                        val v = o.optString("v")
                        if (n.isBlank()) continue
                        if (i.isNotEmpty()) { if (subs.length() < 800) subs.put(JSONObject().put("i", i).put("n", n)) }
                        else if (v.isNotEmpty() && favch.length() < 100) favch.put(JSONObject().put("n", n).put("v", v))
                    }
                    e.putString("favch", favch.toString()).putString("subs", subs.toString())
                }
            }
        }
        e.commit()
        if (plan.hist) PlayHistory.syncReplace(plan.histLocal)
        if (plan.played) PlayLog.syncReplace(plan.playedLocal)
        if (plan.khist) KData.syncReplace(p, plan.khistLocal)
        // Ghi nho trang thai sau dong bo: thoi diem tung nhom + dau van tay du lieu hien tai (de lan sau biet nhom nao do nguoi dung sua)
        val ts = JSONObject()
        val hs = JSONObject()
        for (k in SyncCore.COLLS) {
            ts.put(k, blob.c[k]?.ts ?: 0L)
            hs.put(k, SyncCore.fingerprint(readLocal(p, k)))
        }
        val rm = JSONObject()
        for ((k, v) in blob.rm) rm.put(k, v)
        p.edit().putString(K_TS, ts.toString()).putString(K_HASH, hs.toString())
            .putLong(K_HCH, blob.hch).putLong(K_HCP, blob.hcp).putLong(K_HCK, blob.hck).putString(K_RM, rm.toString()).commit()
        lastApplyAt = System.currentTimeMillis()
        modAt.clear()
        if (plan.pulled) onApplied?.invoke()
    }

    // ------------------------------------------------------------------ Dong bo
    /** Doc ban tren may chu -> gop voi du lieu TV nay -> ghi lai TV nay -> (neu co gi moi) day len. Goi o luong nen. */
    fun syncNow(first: Boolean = false, retry: Int = 0): SyncResult = synchronized(runLock) {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        var code = code() ?: throw SyncException("Chưa có mã đồng bộ")
        try {
            // Ma da bi TV khac doi (Tuy chinh ma) -> tu chuyen sang ma moi, khong tao lai ma cu
            val (real, remoteJson) = fetch(code)
            if (real != code) {
                p.edit().putString(KEY_CODE, real).commit()
                code = real
                onCodeChanged?.invoke(real)
            }
            val remote = SyncCore.parse(remoteJson)
            val now = System.currentTimeMillis()
            val res = SyncCore.merge(localBlob(p, now), remote, first, now)
            apply(p, res.blob, res.plan)
            var pushed = false
            // Ten + bieu tuong profile di kem ma: TV khac nhap ma nay se tu tao profile cung ten. Giu ten cua TV tao ma; chi ghi de khi nguoi dung doi ten.
            val pf = Profiles.active()
            val cur = if (pf != null) pf.name + "|" + pf.icon else ""
            val rname = remoteJson?.optString("pn") ?: ""
            var lastPn = p.getString("cs_pn", "") ?: ""
            if (pf != null && lastPn.isEmpty() && rname.isNotEmpty()) { lastPn = cur; p.edit().putString("cs_pn", cur).commit() }
            val writeName = pf != null && (rname.isEmpty() || cur != lastPn)
            if (res.plan.push || writeName) {
                val js = SyncCore.toJson(res.blob, now)
                if (writeName && pf != null) js.put("pn", pf.name).put("pi", pf.icon)
                else if (rname.isNotEmpty()) js.put("pn", rname).put("pi", remoteJson?.optInt("pi", 0) ?: 0)
                put(code, js)
                if (writeName) p.edit().putString("cs_pn", cur).commit()
                pushed = true
            }
            lastOkAt = System.currentTimeMillis(); lastError = ""
            SyncResult(res.plan.pulled, pushed)
        } catch (e: CodeMovedException) {
            if (retry < 2) return syncNow(first, retry + 1)   // ma vua bi doi giua chung: lan sau fetch() se tu chuyen sang ma moi
            lastError = e.message ?: "Lỗi đồng bộ"
            throw e
        } catch (e: SyncException) {
            lastError = e.message ?: "Lỗi đồng bộ"
            throw e
        }
    }

    /** Tao ma moi (tu tao 8 ky tu, hoac [custom] do nguoi dung tu dat) roi dong bo lan dau. Ma da co nguoi dung -> loi. */
    fun createCode(custom: String? = null): String {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val code: String
        if (custom != null) {
            code = cleanCode(custom) ?: throw SyncException("Mã gồm 6–20 ký tự chữ hoặc số, không dấu")
            if (taken(code))
                throw SyncException("Mã này đã có người dùng — nếu là mã của bạn hãy chọn “Nhập mã”")
        } else {
            var nc = newCode()
            var tries = 0
            while (taken(nc) && tries++ < 5) nc = newCode()
            code = nc
        }
        join(p, code)
        return code
    }

    /** Nhap ma da co (tu TV khac). Lan dau GOP du lieu hai ben. */
    fun joinExisting(raw: String): String {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val code = cleanCode(raw) ?: throw SyncException("Mã gồm 6–20 ký tự chữ hoặc số")
        val (real, d) = fetch(code)
        if (d == null && real == code) throw SyncException("Mã ${pretty(code)} không tồn tại")
        join(p, real)   // ma cu da doi -> vao thang bang ma moi
        return real
    }

    /** Bat dong bo voi ma khoi phuc (khong can kiem tra ma da co du lieu chua: ma cua ho so moi chua co du lieu). Lan dau gop du lieu hai ben. */
    fun startWith(raw: String): String {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val code = cleanCode(raw) ?: throw SyncException("Mã gồm 6–20 ký tự chữ hoặc số")
        join(p, code)
        return code
    }

    private fun join(p: SharedPreferences, code: String) {
        p.edit().putString(KEY_CODE, code).commit()
        try {
            syncNow(true)
        } catch (e: Exception) {
            p.edit().remove(KEY_CODE).commit()   // gop loi giua chung: huy ma de khong bi "may chu thang" lam mat du lieu TV nay
            throw e
        }
        startLoop()
    }

    /**
     * Tuy chinh ma khoi phuc: doi THAT ma tren may chu (du lieu dong bo + tai khoan chuyen sang ma moi), roi doi ma o TV nay.
     * Day du lieu len ma cu truoc de khong mat gi. Ma cu thanh bi danh: TV khac dang dung ma cu tu chuyen sang ma moi o lan dong bo sau.
     * Tra ve ma moi. Loi (ma da co nguoi dung, mat mang...) thi KHONG doi gi ca, van dung ma cu binh thuong.
     */
    fun renameCode(raw: String): String = synchronized(runLock) {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val old = code() ?: throw SyncException("Chưa bật đồng bộ")
        val nc = cleanCode(raw) ?: throw SyncException("Mã gồm 6–20 ký tự chữ hoặc số, không dấu")
        if (nc == old) throw SyncException("Đây đang là mã hiện tại của bạn")
        syncNow()   // dua ban moi nhat len ma cu, de ma moi co du du lieu
        val cur = code() ?: old   // syncNow co the vua tu chuyen sang ma khac
        if (nc == cur) throw SyncException("Đây đang là mã hiện tại của bạn")
        val res = try {
            rpc("sync_rename_code", JSONObject().put("p_old", cur).put("p_new", nc)).trim().trim('"')
        } catch (e: SyncException) {
            if (e.message?.startsWith("Chưa chạy supabase_sync.sql") == true)
                throw SyncException("Cần chạy lại file supabase_sync.sql bản mới trên Supabase (có thêm hàm đổi mã) rồi thử lại")
            throw e
        }
        when (res) {
            "ok" -> {}
            "taken" -> throw SyncException("Mã “${pretty(nc)}” đã có người dùng, hãy chọn mã khác")
            "same" -> throw SyncException("Đây đang là mã hiện tại của bạn")
            "notfound" -> throw SyncException("Không tìm thấy mã hiện tại trên máy chủ, bấm Đồng bộ ngay rồi thử lại")
            else -> throw SyncException("Không đổi được mã ($res)")
        }
        p.edit().putString(KEY_CODE, nc).commit()
        // Xac nhan ma moi dung duoc that su (doc lai tu may chu)
        try { get(nc) } catch (e: SyncException) { }
        lastError = ""
        nc
    }

    fun leave() {
        stopLoop()
        sp?.edit()?.remove(KEY_CODE)?.commit()
    }

    /** Day du lieu TV nay len, GHI DE ca dam may (moi nhom duoc coi la moi sua). */
    fun forcePush() {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val code0 = code() ?: throw SyncException("Chưa có mã đồng bộ")
        synchronized(runLock) {
            val code = followCode(p, code0)
            val now = System.currentTimeMillis()
            val l = localBlob(p, now)
            val c = HashMap<String, SyncCore.Coll>()
            for ((k, v) in l.c) c[k] = SyncCore.Coll(now, v.d)
            val m = SyncCore.merge(SyncCore.Blob(c, l.hch, l.hcp, l.rm, l.hist, l.played, l.khist, l.hck), null, false, now)
            put(code, SyncCore.toJson(m.blob, now))
            apply(p, m.blob, SyncCore.Plan())
            lastOkAt = System.currentTimeMillis(); lastError = ""
        }
    }

    /** Lay du lieu tren dam may ve, GHI DE du lieu TV nay (nen Sao luu Yeu thich truoc). */
    fun forcePull() {
        val p = sp ?: throw SyncException("Chưa sẵn sàng")
        val code0 = code() ?: throw SyncException("Chưa có mã đồng bộ")
        synchronized(runLock) {
            val code = followCode(p, code0)
            val r = SyncCore.parse(get(code)) ?: throw SyncException("Mã ${pretty(code)} chưa có dữ liệu để lấy về")
            val plan = SyncCore.Plan()
            plan.apply.addAll(SyncCore.COLLS)
            plan.hist = true
            plan.played = true
            plan.khist = true
            plan.pulled = true
            plan.histLocal = r.hist
            plan.playedLocal = r.played
            plan.khistLocal = r.khist
            val c = HashMap<String, SyncCore.Coll>()
            for (k in SyncCore.COLLS) c[k] = r.c[k] ?: SyncCore.Coll(0L, emptyList())
            apply(p, SyncCore.Blob(c, r.hch, r.hcp, r.rm, r.hist, r.played, r.khist, r.hck), plan)
            lastOkAt = System.currentTimeMillis(); lastError = ""
        }
    }

    /** Chay [block] khi khong co lan dong bo nao dang chay (dung khi doi profile). */
    fun <T> exclusive(block: () -> T): T = synchronized(runLock) { block() }

    class PeekInfo(val name: String, val icon: Int, val code: String)

    /** Xem truoc 1 ma khoi phuc: null = ma khong ton tai; co thi kem ten + bieu tuong profile (ten rong neu may chu chua luu). */
    fun peek(raw: String): PeekInfo? {
        val code = cleanCode(raw) ?: throw SyncException("Mã gồm 6–20 ký tự chữ hoặc số")
        val (real, j) = fetch(code)   // ma cu da doi sang ma moi: van vao duoc, tu dung ma moi
        if (j == null) return null
        return PeekInfo(j.optString("pn", "").take(20), maxOf(0, j.optInt("pi", 0)), real)
    }

    // ---- Ho so (tai khoan) tren may chu: ten + mat khau -> ma khoi phuc. Ten khong trung nhau; mat khau chi de tranh trung ho so. ----
    fun validName(n: String): Boolean {
        val t = n.trim()
        return t.isNotEmpty() && t.length <= 20 && SyncCore.nkey(t).isNotEmpty()
    }

    private fun acct(fn: String, body: JSONObject): String {
        try {
            return rpc(fn, body).trim()
        } catch (e: SyncException) {
            if (e.message?.startsWith("Dữ liệu bị từ chối") == true) throw SyncException("Tên hoặc mật khẩu không hợp lệ (mật khẩu 3–40 ký tự)")
            throw e
        }
    }

    /** true = tao duoc, false = ten da co nguoi dung. */
    fun acctCreate(name: String, pass: String, code: String): Boolean =
        acct("acct_create", JSONObject().put("p_name", name.trim()).put("p_key", SyncCore.nkey(name)).put("p_pass", pass).put("p_code", code)) == "true"

    /** Dang nhap: dung -> (ten, ma khoi phuc); sai ten / mat khau -> null. */
    fun acctLogin(name: String, pass: String): Pair<String, String>? {
        val t = acct("acct_login", JSONObject().put("p_key", SyncCore.nkey(name)).put("p_pass", pass))
        if (t.isEmpty() || t == "null") return null
        val j = JSONObject(t)
        val code = j.optString("code")
        return if (code.isEmpty()) null else Pair(j.optString("name"), code)
    }

    /** true = doi duoc, false = ten moi da co nguoi dung. */
    fun acctRename(code: String, name: String): Boolean =
        acct("acct_rename", JSONObject().put("p_code", code).put("p_name", name.trim()).put("p_key", SyncCore.nkey(name))) == "true"

    /** Doi mat khau cua ho so dang dung (can ma khoi phuc cua ho so). */
    fun acctSetPass(code: String, pass: String): Boolean {
        if (pass.length < 3 || pass.length > 40) throw SyncException("Mật khẩu 3–40 ký tự")
        return acct("acct_setpass", JSONObject().put("p_code", code).put("p_pass", pass)) == "true"
    }

    /** Dang ky ho so moi voi ma khoi phuc tu dong. Tra ve ma; null = ten da co nguoi dung. */
    fun registerAccount(name: String, pass: String): String? {
        if (!validName(name)) throw SyncException("Tên không hợp lệ (chữ hoặc số, tối đa 20 ký tự)")
        if (pass.length < 3 || pass.length > 40) throw SyncException("Mật khẩu 3–40 ký tự")
        val code = newCode()
        return if (acctCreate(name, pass, code)) code else null
    }

    /** Tom tat de bao cho nguoi dung. */
    fun summary(p: SharedPreferences): String {
        val pl = arr(p.getString("favpl", null)).length()
        val v = arr(p.getString("favs", null)).length()
        val ch = readLocal(p, "chs").size
        return "$pl danh sách phát · $v video · $ch kênh · ${PlayHistory.size()} bài đã nghe"
    }
}
