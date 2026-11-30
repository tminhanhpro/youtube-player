package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Danh sach bai yeu thich (luu tren TV, khoa "favs"). Bai moi them nam tren cung. */
object Favs {
    private const val MAX = 300

    fun load(sp: SharedPreferences): MutableList<SearchHit> {
        val out = ArrayList<SearchHit>()
        try {
            val arr = JSONArray(sp.getString("favs", null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                if (id.isNotBlank() && out.none { it.videoId == id }) {
                    out.add(SearchHit(id, o.optString("t"), o.optString("c"), o.optInt("d", 0)))
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(sp: SharedPreferences, list: List<SearchHit>) {
        val arr = JSONArray()
        list.take(MAX).forEach {
            arr.put(JSONObject().put("id", it.videoId).put("t", it.title).put("c", it.channel).put("d", it.durationSec))
        }
        sp.edit().putString("favs", arr.toString()).apply()
    }
}

/** Kenh yeu thich: luu ten kenh + 1 ma video bat ky cua kenh do (de mo kenh bang "ch:<ma video>"). Khoa "favch". */
data class FavChannel(val name: String, val videoId: String)

object FavChannels {
    private const val MAX = 100

    fun load(sp: SharedPreferences): MutableList<FavChannel> {
        val out = ArrayList<FavChannel>()
        try {
            val arr = JSONArray(sp.getString("favch", null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val n = o.optString("n")
                val v = o.optString("v")
                if (n.isNotBlank() && v.isNotBlank() && out.none { it.name.equals(n, true) }) out.add(FavChannel(n, v))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(sp: SharedPreferences, list: List<FavChannel>) {
        val arr = JSONArray()
        list.take(MAX).forEach { arr.put(JSONObject().put("n", it.name).put("v", it.videoId)) }
        sp.edit().putString("favch", arr.toString()).apply()
    }
}

/**
 * Danh sach phat yeu thich (khoa "favpl"). Hai loai:
 *  - Da luu tu hang doi: plId = "", items = cac bai luc luu, ten = ngay gio luu.
 *  - Playlist YouTube yeu thich tu ket qua tim kiem: plId = ma playlist, items trong (tai khi mo).
 */
data class FavPlaylist(
    val id: String, val name: String, val plId: String, val count: Int,
    val thumb: String, val ts: Long, val items: List<SearchHit>
)

object FavPlaylists {
    private const val MAX = 60
    private const val MAX_ITEMS = 200

    fun load(sp: SharedPreferences): MutableList<FavPlaylist> {
        val out = ArrayList<FavPlaylist>()
        try {
            val arr = JSONArray(sp.getString("favpl", null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("i")
                if (id.isBlank() || out.any { it.id == id }) continue
                val its = ArrayList<SearchHit>()
                val ja = o.optJSONArray("it")
                if (ja != null) for (k in 0 until ja.length()) {
                    val x = ja.getJSONObject(k)
                    val vid = x.optString("id")
                    if (vid.isNotBlank()) its.add(SearchHit(vid, x.optString("t"), x.optString("c"), x.optInt("d", 0)))
                }
                val pl = o.optString("p")
                if (pl.isEmpty() && its.isEmpty()) continue
                out.add(FavPlaylist(id, o.optString("n"), pl, o.optInt("c", its.size), o.optString("th"), o.optLong("ts", 0L), its))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(sp: SharedPreferences, list: List<FavPlaylist>) {
        val arr = JSONArray()
        list.take(MAX).forEach { f ->
            val o = JSONObject().put("i", f.id).put("n", f.name).put("p", f.plId).put("c", f.count).put("th", f.thumb).put("ts", f.ts)
            val ja = JSONArray()
            f.items.take(MAX_ITEMS).forEach { ja.put(JSONObject().put("id", it.videoId).put("t", it.title).put("c", it.channel).put("d", it.durationSec)) }
            o.put("it", ja)
            arr.put(o)
        }
        sp.edit().putString("favpl", arr.toString()).apply()
    }
}

/** Tach ma playlist tu link (...list=MA) hoac tu chinh ma (id cuoi trong link playlist). Khong phai playlist -> null. */
object PlaylistLink {
    private val BARE = Regex("^(PL|FL|UU|OLAK5uy_)[A-Za-z0-9_-]{10,}$")
    private val LIST = Regex("[?&]list=([A-Za-z0-9_-]+)")

    fun parse(input: String): String? {
        val s = input.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        if (BARE.matches(s)) return s
        if (!s.contains("youtu") || !s.contains("list=")) return null
        return LIST.find(s)?.groupValues?.get(1)?.takeIf { it.length >= 10 }
    }
}

data class FavBackupInfo(val ts: Long, val pls: Int, val vids: Int, val chs: Int)

/**
 * Backup/khoi phuc Yeu thich (ca 3 tab: danh sach phat "favpl", video "favs", kenh "favch").
 * Ban backup nam trong file rieng "favbackup" cua app (khong bi anh huong khi xoa/sua Yeu thich) va con nguyen
 * khi cai de len ban moi (cung applicationId + chu ky).
 */
object FavBackup {
    private const val FILE = "favbackup"

    private fun cnt(s: String?): Int = try { JSONArray(s ?: "[]").length() } catch (e: Exception) { 0 }

    fun info(ctx: Context): FavBackupInfo? {
        val b = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val ts = b.getLong("ts", 0L)
        if (ts == 0L) return null
        return FavBackupInfo(ts, cnt(b.getString("favpl", null)), cnt(b.getString("favs", null)), cnt(b.getString("favch", null)))
    }

    fun save(ctx: Context, sp: SharedPreferences): FavBackupInfo? {
        val ok = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("favpl", sp.getString("favpl", null) ?: "[]")
            .putString("favs", sp.getString("favs", null) ?: "[]")
            .putString("favch", sp.getString("favch", null) ?: "[]")
            .putLong("ts", System.currentTimeMillis())
            .commit()
        return if (ok) info(ctx) else null
    }

    fun restore(ctx: Context, sp: SharedPreferences): Boolean {
        val b = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (b.getLong("ts", 0L) == 0L) return false
        return sp.edit()
            .putString("favpl", b.getString("favpl", null) ?: "[]")
            .putString("favs", b.getString("favs", null) ?: "[]")
            .putString("favch", b.getString("favch", null) ?: "[]")
            .commit()
    }
}
