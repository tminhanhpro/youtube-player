package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Yeu thich + Lich su "bai hay hat" RIENG cua che do KARAOKE (package vn.savify.skaraoke).
 * - Doc lap hoan toan voi Yeu thich / Nghe gan day cua 2 che do MUSIC,KARAOKE va YOUTUBE.
 * - Nam trong kho "settings" cua profile dang dung => doi profile (tai khoan) la doi theo (xem Profiles.SCOPED).
 * - Dong bo theo tai khoan qua CloudSync / SyncCore (nhom "kfavs" + danh sach "kh").
 *
 * kfavs : [{id,t,c,d}]            (giong Yeu thich video)
 * khist : [{i,t,c,d,n,m,l}]       (giong lich su nghe: n = so lan hat, l = lan hat cuoi, ms)
 */
object KData {
    const val K_FAVS = "kfavs"
    const val K_HIST = "khist"
    const val K_HCK = "cs_hck"      // thoi diem xoa het lich su karaoke
    private const val K_RM = "cs_rm" // bia mo khi xoa 1 bai (dung chung voi lich su khac, khoa "k:<id>")
    const val FAV_MAX = 300
    const val HIST_MAX = 600

    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun arr(s: String?): JSONArray = try { JSONArray(s ?: "[]") } catch (e: Exception) { JSONArray() }

    // ------------------------------------------------------------------ Yeu thich
    @Synchronized
    fun favs(ctx: Context): List<JSONObject> {
        val a = arr(sp(ctx).getString(K_FAVS, null))
        val out = ArrayList<JSONObject>()
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { out.add(it) }
        return out
    }

    fun isFav(ctx: Context, id: String): Boolean = favs(ctx).any { it.optString("id") == id }

    /** Bat/tat yeu thich 1 bai. Bai moi them len dau danh sach. */
    @Synchronized
    fun setFav(ctx: Context, id: String, title: String, channel: String, dur: Int, on: Boolean) {
        if (id.isBlank()) return
        val cur = favs(ctx).filter { it.optString("id") != id }.toMutableList()
        if (on) cur.add(0, JSONObject().put("id", id).put("t", title).put("c", channel).put("d", maxOf(0, dur)))
        val a = JSONArray()
        for (o in cur.take(FAV_MAX)) a.put(o)
        sp(ctx).edit().putString(K_FAVS, a.toString()).commit()
    }

    /** Dien thoai cu (luu yeu thich o localStorage) day len lan dau: chi them bai chua co. */
    @Synchronized
    fun importFavs(ctx: Context, list: List<JSONObject>) {
        val cur = favs(ctx).toMutableList()
        val have = HashSet<String>(); cur.forEach { have.add(it.optString("id")) }
        var changed = false
        for (o in list) {
            val id = o.optString("id")
            if (id.isBlank() || !have.add(id)) continue
            cur.add(JSONObject().put("id", id).put("t", o.optString("t")).put("c", o.optString("c")).put("d", maxOf(0, o.optInt("d", 0))))
            changed = true
        }
        if (!changed) return
        val a = JSONArray()
        for (o in cur.take(FAV_MAX)) a.put(o)
        sp(ctx).edit().putString(K_FAVS, a.toString()).commit()
    }

    // ------------------------------------------------------------------ Lich su hat
    private fun heList(ctx: Context): MutableList<SyncCore.HE> {
        val a = arr(sp(ctx).getString(K_HIST, null))
        val out = ArrayList<SyncCore.HE>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            SyncCore.heOf(o, false)?.let { out.add(it) }
        }
        return out
    }

    private fun save(ctx: Context, list: List<SyncCore.HE>) {
        val a = JSONArray()
        for (e in list.take(HIST_MAX)) a.put(SyncCore.heJson(e, false))
        sp(ctx).edit().putString(K_HIST, a.toString()).commit()
    }

    /** Ghi 1 lan hat (goi khi bai bat dau phat that su). */
    @Synchronized
    fun recordPlay(ctx: Context, id: String, title: String, channel: String, dur: Int) {
        if (id.isBlank()) return
        val now = System.currentTimeMillis()
        val list = heList(ctx)
        val e = list.firstOrNull { it.i == id }
        if (e == null) {
            list.add(SyncCore.HE(id, title, channel, maxOf(0, dur), 1, 0, now, null))
        } else {
            e.n += 1
            e.l = now
            if (title.isNotBlank() && !title.startsWith("YouTube · ")) e.t = title
            if (channel.isNotBlank()) e.c = channel
            if (dur > 0) e.d = dur
        }
        // giu bai hat nhieu / gan day nhat khi vuot tran
        val sorted = list.sortedWith(compareByDescending<SyncCore.HE> { it.n >= 2 }.thenByDescending { it.l })
        save(ctx, sorted)
    }

    /** Danh sach lich su: byCount = bai hat nhieu lan truoc (roi moi nhat), nguoc lai = moi hat gan day truoc. */
    @Synchronized
    fun hist(ctx: Context, byCount: Boolean): List<SyncCore.HE> {
        val l = heList(ctx)
        return if (byCount) l.sortedWith(compareByDescending<SyncCore.HE> { it.n }.thenByDescending { it.l })
        else l.sortedByDescending { it.l }
    }

    /** Xoa 1 bai khoi lich su (co bia mo de may khac cung bo bai nay). */
    @Synchronized
    fun removeHist(ctx: Context, id: String) {
        val p = sp(ctx)
        val now = System.currentTimeMillis()
        val rm = try { JSONObject(p.getString(K_RM, null) ?: "{}") } catch (e: Exception) { JSONObject() }
        rm.put("k:$id", now)
        p.edit().putString(K_RM, rm.toString()).commit()
        save(ctx, heList(ctx).filter { it.i != id })
    }

    @Synchronized
    fun clearHist(ctx: Context) {
        sp(ctx).edit().putString(K_HIST, "[]").putLong(K_HCK, System.currentTimeMillis()).commit()
    }

    // ------------------------------------------------------------------ Dong bo
    @Synchronized
    fun syncExport(p: SharedPreferences): List<SyncCore.HE> {
        val a = arr(p.getString(K_HIST, null))
        val out = ArrayList<SyncCore.HE>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            SyncCore.heOf(o, false)?.let { out.add(it) }
        }
        return out
    }

    @Synchronized
    fun syncReplace(p: SharedPreferences, list: List<SyncCore.HE>) {
        val a = JSONArray()
        for (e in list.take(HIST_MAX)) a.put(SyncCore.heJson(e, false))
        p.edit().putString(K_HIST, a.toString()).commit()
    }
}
