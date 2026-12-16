package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Profile (ho so nguoi dung): moi profile co rieng Yeu thich, Kenh dang ky, Danh sach phat, Lich su nghe, Da phat, goi y tim kiem,
 * the loai, chip Tim nhanh, muc chan goi y va MA KHOI PHUC (dong bo). Cai dat chung cua TV (giao dien, chat luong, mang...) khong doi theo profile.
 *
 * Cach lam: du lieu cua profile DANG DUNG nam o cho cu (SharedPreferences "settings" + 2 file lich su), nen toan bo app khong phai sua.
 * Khi doi profile: chep du lieu profile cu vao "ngan" rieng, xoa du lieu dang dung, nap du lieu profile moi, roi ve lai man hinh (recreate).
 * Profile dau tien duoc tao se NHAN LUON du lieu dang co tren TV (khong mat gi).
 */
object Profiles {
    class Profile(val id: String, var name: String, var icon: Int)
    class Created(val id: String, val reload: Boolean)

    /** 10 bieu tuong lam san: (bieu tuong, mau nen) */
    val ICONS: List<Pair<String, Int>> = listOf(
        "🎤" to 0xFFE53935.toInt(), "🎸" to 0xFFFB8C00.toInt(), "🎧" to 0xFF3949AB.toInt(), "🎵" to 0xFF8E24AA.toInt(), "❤️" to 0xFFD81B60.toInt(),
        "⭐" to 0xFFF9A825.toInt(), "🌸" to 0xFFEC407A.toInt(), "🐱" to 0xFF00897B.toInt(), "🚀" to 0xFF1E88E5.toInt(), "👑" to 0xFF6D4C41.toInt()
    )

    /** Khoa trong kho cai dat thuoc ve tung profile. */
    private val SCOPED = setOf(
        "favs", "favch", "favpl", "pins", "pinseen", "resume", "subs", "qhist", "qcount", "tslots", "blocked", "quick", "cats2", "cats",
        "feedcache", "relcache", "hotcache", "synccode", "cs_ts", "cs_hash", "cs_hch", "cs_hcp", "cs_rm", "cs_pn",
        "kfavs", "khist", "cs_hck",   // Yeu thich + lich su rieng cua che do KARAOKE (di theo tai khoan)
        "queue"                      // Hang doi phat nhac: moi tai khoan mot hang doi rieng
    )
    private val FILES = listOf("play_history.json", "play_log.json")

    private var app: Context? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun reg(): SharedPreferences? = app?.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    fun list(): List<Profile> {
        val r = reg() ?: return emptyList()
        val out = ArrayList<Profile>()
        try {
            val a = JSONArray(r.getString("list", null) ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) out.add(Profile(id, o.optString("n"), cleanIcon(o.optInt("i", 0))))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun save(list: List<Profile>, active: String?) {
        val a = JSONArray()
        for (p in list) a.put(JSONObject().put("id", p.id).put("n", p.name).put("i", p.icon))
        val e = reg()?.edit() ?: return
        e.putString("list", a.toString())
        if (active != null) e.putString("active", active)
        e.commit()
    }

    fun active(): Profile? {
        val id = reg()?.getString("active", null) ?: return null
        return list().firstOrNull { it.id == id }
    }

    fun count() = list().size

    fun findByName(name: String): Profile? {
        val k = SyncCore.nkey(name)
        return list().firstOrNull { SyncCore.nkey(it.name) == k }
    }

    private fun cleanIcon(i: Int) = if (i in ICONS.indices) i else 0
    private fun cleanName(n: String) = n.trim().replace(Regex("\\s+"), " ").take(20)
    private fun newId() = "p" + java.lang.Long.toString(System.currentTimeMillis(), 36) + (0..1295).random().toString(36)

    // ------------------------------------------------------------------ ngan du lieu
    private fun stashDir(id: String): File = File(app!!.filesDir, "profiles/$id")

    private fun stash(id: String, sp: SharedPreferences): Boolean {
        val ctx = app ?: return false
        val o = JSONObject()
        for ((k, v) in sp.all) {
            if (k !in SCOPED) continue
            when (v) {
                is String -> o.put(k, v)
                is Long -> o.put(k, v)
                is Int -> o.put(k, v.toLong())
                is Boolean -> o.put(k, v)
            }
        }
        val dir = stashDir(id)
        try {
            dir.mkdirs()
            for (f in FILES) {
                val src = File(ctx.filesDir, f)
                val dst = File(dir, f)
                if (src.exists()) src.copyTo(dst, overwrite = true) else dst.delete()
            }
        } catch (e: Exception) {
            return false
        }
        val txt = o.toString()
        if (reg()?.edit()?.putString("stash_$id", txt)?.commit() != true) return false
        return reg()?.getString("stash_$id", null) == txt   // doc lai kiem tra: khong khop thi KHONG xoa du lieu dang dung
    }

    /**
     * Luoi an toan truoc khi xoa du lieu dang dung: neu co Yeu thich thi sao 1 ban Backup (Backup Center) cua ho so sap roi di,
     * de du co su co gi cung khoi phuc lai duoc. Loi o day khong chan viec doi profile.
     */
    private fun safetyBackup(sp: SharedPreferences) {
        val ctx = app ?: return
        try {
            fun has(k: String): Boolean { val t = sp.getString(k, null)?.trim() ?: return false; return t.isNotEmpty() && t != "[]" }
            if (has("favs") || has("favpl") || has("favch")) FavBackup.create(ctx, sp)
        } catch (e: Throwable) {
        }
    }

    private fun wipe(sp: SharedPreferences) {
        CloudSync.quiet()   // xoa/nap du lieu khi doi profile khong duoc tinh la "nguoi dung vua sua" (tranh day du lieu rong len may chu)
        val e = sp.edit()
        for (k in sp.all.keys) if (k in SCOPED) e.remove(k)
        e.commit()
        val ctx = app ?: return
        for (f in FILES) try { File(ctx.filesDir, f).delete() } catch (x: Exception) { }
    }

    private fun restoreFrom(id: String, sp: SharedPreferences) {
        val ctx = app ?: return
        val txt = reg()?.getString("stash_$id", null)
        if (txt != null) try {
            val o = JSONObject(txt)
            val e = sp.edit()
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (k !in SCOPED) continue
                when (val v = o.opt(k)) {
                    is String -> e.putString(k, v)
                    is Number -> e.putLong(k, v.toLong())
                    is Boolean -> e.putBoolean(k, v)
                }
            }
            e.commit()
        } catch (x: Exception) {
        }
        val dir = stashDir(id)
        for (f in FILES) try {
            val s = File(dir, f)
            if (s.exists()) s.copyTo(File(ctx.filesDir, f), overwrite = true)
        } catch (x: Exception) {
        }
        CloudSync.quiet()
    }

    /** Nap lai cac bo nho dem trong RAM theo du lieu moi. */
    private fun reloadSingletons(sp: SharedPreferences) {
        val ctx = app ?: return
        PlayHistory.reload(ctx)
        PlayLog.reload(ctx)
        Blocked.init(sp)
    }

    // ------------------------------------------------------------------ thao tac (goi trong CloudSync.exclusive, KHONG tren luong giao dien neu co the)
    /** Tao profile. Profile dau tien nhan du lieu dang co (reload=false). Profile tiep theo: bat dau trong, doi sang profile moi (reload=true). */
    fun create(name: String, icon: Int, sp: SharedPreferences): Created? {
        val nm = cleanName(name)
        if (nm.isEmpty()) return null
        val list = ArrayList(list())
        val id = newId()
        val p = Profile(id, nm, cleanIcon(icon))
        if (list.isEmpty()) {
            list.add(p); save(list, id)
            return Created(id, false)
        }
        val cur = active()
        if (cur != null && !stash(cur.id, sp)) return null   // khong du cho luu -> khong lam gi, tranh mat du lieu
        safetyBackup(sp)
        wipe(sp)
        list.add(p); save(list, id)
        reloadSingletons(sp)
        return Created(id, true)
    }

    fun switchTo(id: String, sp: SharedPreferences): Boolean {
        val list = list()
        val cur = active()
        if (list.none { it.id == id } || cur?.id == id) return false
        if (cur != null && !stash(cur.id, sp)) return false
        safetyBackup(sp)
        wipe(sp)
        restoreFrom(id, sp)
        save(list, id)
        reloadSingletons(sp)
        return true
    }

    fun update(id: String, name: String, icon: Int): Boolean {
        val nm = cleanName(name)
        if (nm.isEmpty()) return false
        val list = list()
        list.firstOrNull { it.id == id }?.let { it.name = nm; it.icon = cleanIcon(icon) }
        save(list, null)
        return true
    }

    /** Xoa profile va TOAN BO du lieu cua no. Xoa profile dang dung thi chuyen sang profile con lai (hoac ve trang thai chua co profile). */
    fun remove(id: String, sp: SharedPreferences) {
        val cur = active()
        val rest = list().filter { it.id != id }
        reg()?.edit()?.remove("stash_$id")?.commit()
        try { stashDir(id).deleteRecursively() } catch (e: Exception) { }
        if (cur?.id == id) {
            wipe(sp)
            if (rest.isNotEmpty()) {
                restoreFrom(rest[0].id, sp)
                save(rest, rest[0].id)
            } else {
                save(rest, null)
                reg()?.edit()?.remove("active")?.commit()
            }
            reloadSingletons(sp)
        } else save(rest, null)
    }

    /** Viec "nhap ma khoi phuc" can lam sau khi ve lai man hinh (sau khi doi profile). */
    fun setPendingJoin(code: String) { reg()?.edit()?.putString("pending", code)?.commit() }
    fun takePendingJoin(): String? {
        val r = reg() ?: return null
        val c = r.getString("pending", null)
        if (c != null) r.edit().remove("pending").commit()
        return c
    }
}
