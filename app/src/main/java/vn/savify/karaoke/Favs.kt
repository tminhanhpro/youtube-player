package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import java.io.File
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
    private const val MAX = 300        // = gioi han app Tizen (de dong bo 2 chieu khong cat bot)
    private const val MAX_ITEMS = 1000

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

    /** Them playlist YouTube vao dau danh sach yeu thich. Tra ve false neu da co. */
    fun addYoutube(sp: SharedPreferences, h: SearchHit): Boolean {
        val list = load(sp)
        if (list.any { it.plId == h.videoId }) return false
        val now = System.currentTimeMillis()
        list.add(0, FavPlaylist(now.toString(), h.title.ifBlank { "Danh sách phát" }, h.videoId, h.count, h.thumb, now, emptyList()))
        save(sp, list)
        return true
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

class FavBackupResult(val status: String, val info: FavBackupInfo?, val external: Boolean = false) // status: ok | same | full | error

/**
 * Kho backup Yeu thich: moi ban backup la 1 file trong filesDir/fav_backups (ten file mang san ngay gio + so luong,
 * nen liet ke khong phai doc noi dung). Moi ban gom ca 3 tab: danh sach phat "favpl", video "favs", kenh "favch".
 * filesDir nam trong bo nho rieng cua app: giu nguyen khi cai de len ban moi (cung applicationId + chu ky).
 */
object FavBackup {
    const val MAX = 30
    private val EXT_NAME = Regex("^yt-fav-(\\d+)_\\d+_\\d+_\\d+\\.json$")
    private val NAME = Regex("^fav_(\\d+)_(\\d+)_(\\d+)_(\\d+)\\.json$")

    private fun dir(ctx: Context): File = File(ctx.filesDir, "fav_backups").apply { mkdirs() }
    private fun fileOf(ctx: Context, i: FavBackupInfo) = File(dir(ctx), "fav_${i.ts}_${i.pls}_${i.vids}_${i.chs}.json")
    private fun cnt(s: String?): Int = try { JSONArray(s ?: "[]").length() } catch (e: Exception) { 0 }

    private fun write(ctx: Context, info: FavBackupInfo, favpl: String, favs: String, favch: String): Boolean = try {
        val o = JSONObject().put("ts", info.ts).put("favpl", favpl).put("favs", favs).put("favch", favch)
        val f = fileOf(ctx, info)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(o.toString(), Charsets.UTF_8)
        tmp.renameTo(f) || run { f.delete(); tmp.renameTo(f) }
    } catch (e: Exception) {
        false
    }

    /** Ban backup don cua phien ban truoc (SharedPreferences "favbackup") -> chuyen thanh 1 file trong kho moi. */
    private fun migrate(ctx: Context) {
        try {
            val b = ctx.getSharedPreferences("favbackup", Context.MODE_PRIVATE)
            val ts = b.getLong("ts", 0L)
            if (ts == 0L) return
            val pl = b.getString("favpl", null) ?: "[]"
            val fv = b.getString("favs", null) ?: "[]"
            val ch = b.getString("favch", null) ?: "[]"
            if (write(ctx, FavBackupInfo(ts, cnt(pl), cnt(fv), cnt(ch)), pl, fv, ch)) b.edit().clear().commit()
        } catch (e: Exception) {
        }
    }

    /** Cac ban backup, moi nhat truoc. */
    fun list(ctx: Context): List<FavBackupInfo> {
        migrate(ctx)
        val out = ArrayList<FavBackupInfo>()
        dir(ctx).listFiles()?.forEach { f ->
            val m = NAME.matchEntire(f.name) ?: return@forEach
            val g = m.groupValues
            out.add(FavBackupInfo(g[1].toLong(), g[2].toInt(), g[3].toInt(), g[4].toInt()))
        }
        return out.sortedByDescending { it.ts }
    }

    private fun read(ctx: Context, ts: Long): JSONObject? {
        val i = list(ctx).firstOrNull { it.ts == ts } ?: return null
        return try { JSONObject(fileOf(ctx, i).readText(Charsets.UTF_8)) } catch (e: Exception) { null }
    }

    /** Tao them 1 ban backup moi tu Yeu thich hien tai (khong ghi de ban cu). */
    fun create(ctx: Context, sp: SharedPreferences): FavBackupResult {
        val pl = sp.getString("favpl", null) ?: "[]"
        val fv = sp.getString("favs", null) ?: "[]"
        val ch = sp.getString("favch", null) ?: "[]"
        val all = list(ctx)
        val latest = all.firstOrNull()
        if (latest != null) {
            val o = read(ctx, latest.ts)
            if (o != null && o.optString("favpl") == pl && o.optString("favs") == fv && o.optString("favch") == ch)
                return FavBackupResult("same", latest)
        }
        if (all.size >= MAX) return FavBackupResult("full", null)
        val info = FavBackupInfo(maxOf(System.currentTimeMillis(), (latest?.ts ?: 0L) + 1), cnt(pl), cnt(fv), cnt(ch))
        if (!write(ctx, info, pl, fv, ch)) return FavBackupResult("error", null)
        return FavBackupResult("ok", info, mirrorOne(ctx, info))
    }

    private fun rawJson(ctx: Context, ts: Long): String? {
        val i = list(ctx).firstOrNull { it.ts == ts } ?: return null
        return try { fileOf(ctx, i).readText(Charsets.UTF_8) } catch (e: Exception) { null }
    }

    /** Sao 1 ban backup ra thu muc Tai xuong (con khi go app). */
    fun mirrorOne(ctx: Context, i: FavBackupInfo): Boolean {
        val js = rawJson(ctx, i.ts) ?: return false
        return BackupMirror.write(ctx, BackupMirror.nameOf(i), js)
    }

    /** Sao tat ca ban backup chua co ra Tai xuong. Tra ve so ban da co ban sao ben ngoai. */
    fun mirrorAll(ctx: Context): Int = list(ctx).count { mirrorOne(ctx, it) }

    /** Nap cac ban backup co san ben ngoai (vd sau khi cai lai app) ma trong app chua co. Tra ve so ban nap them. */
    fun syncExternal(ctx: Context): Int {
        val have = list(ctx).map { it.ts }.toHashSet()
        var n = 0
        for ((name, json) in BackupMirror.readAll(ctx)) {
            if (have.size >= MAX) break
            val ts = EXT_NAME.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            if (ts in have) continue
            try {
                val o = JSONObject(json)
                val pl = o.optString("favpl", "[]")
                val fv = o.optString("favs", "[]")
                val ch = o.optString("favch", "[]")
                if (write(ctx, FavBackupInfo(ts, cnt(pl), cnt(fv), cnt(ch)), pl, fv, ch)) { have.add(ts); n++ }
            } catch (e: Exception) {
            }
        }
        return n
    }

    /** Khoi phuc ca 3 tab ve dung ban backup [ts]. */
    fun restore(ctx: Context, sp: SharedPreferences, ts: Long): Boolean {
        val o = read(ctx, ts) ?: return false
        return sp.edit()
            .putString("favpl", o.optString("favpl", "[]"))
            .putString("favs", o.optString("favs", "[]"))
            .putString("favch", o.optString("favch", "[]"))
            .commit()
    }

    fun delete(ctx: Context, ts: Long): Boolean {
        val i = list(ctx).firstOrNull { it.ts == ts } ?: return false
        BackupMirror.delete(ctx, BackupMirror.nameOf(i)) // xoa luon ban sao ngoai, khong thi lan sau se tu nap lai
        return fileOf(ctx, i).delete()
    }
}


/** Kenh ghim (chi dung trong STUBE): n = ten kenh, v = ma 1 video cua kenh, a = anh dai dien. Khoa "pins", dong bo theo tai khoan. */
data class PinChannel(val name: String, val videoId: String, val avatar: String = "", val folder: String = "")

object PinChannels {
    private const val MAX = 30

    fun load(sp: SharedPreferences): MutableList<PinChannel> {
        val out = ArrayList<PinChannel>()
        try {
            val arr = JSONArray(sp.getString("pins", null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val n = o.optString("n")
                val v = o.optString("v")
                if (n.isNotBlank() && v.isNotBlank() && out.none { it.name.equals(n, true) }) out.add(PinChannel(n, v, o.optString("a"), o.optString("s")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(sp: SharedPreferences, list: List<PinChannel>) {
        val arr = JSONArray()
        list.take(MAX).forEach { arr.put(JSONObject().put("n", it.name).put("v", it.videoId).put("a", it.avatar).put("s", it.folder)) }
        sp.edit().putString("pins", arr.toString()).apply()
    }

    /** Ma video moi nhat da thay cua tung kenh ghim (chi tren may nay): de biet kenh nao co video MOI. */
    fun seen(sp: SharedPreferences): JSONObject =
        try { JSONObject(sp.getString("pinseen", null) ?: "{}") } catch (e: Exception) { JSONObject() }

    fun setSeen(sp: SharedPreferences, name: String, id: String) {
        val j = seen(sp)
        j.put(name.lowercase(), id)
        sp.edit().putString("pinseen", j.toString()).apply()
    }
}

/** Video dang xem do (STUBE Old): id -> ten, kenh, thoi luong, vi tri (ms), thoi diem. Khoa "resume", chi tren may nay. */
class ResumeItem(val hit: SearchHit, val posMs: Long, val ts: Long)

object ResumeStore {
    private const val MAX = 12

    fun load(sp: SharedPreferences): MutableList<ResumeItem> {
        val out = ArrayList<ResumeItem>()
        try {
            val arr = JSONArray(sp.getString("resume", null) ?: return out)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("i")
                if (id.isBlank()) continue
                out.add(ResumeItem(SearchHit(id, o.optString("t"), o.optString("c"), o.optInt("d", 0)), o.optLong("p", 0L), o.optLong("ts", 0L)))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun put(sp: SharedPreferences, h: SearchHit, posMs: Long, durSec: Int) {
        val list = load(sp).filter { it.hit.videoId != h.videoId }.toMutableList()
        val dur = if (durSec > 0) durSec else h.durationSec
        // gan het hoac moi bat dau thi khong tinh la xem do
        val finished = dur > 0 && posMs > (dur - 20) * 1000L
        if (!finished && posMs >= 30_000L) list.add(0, ResumeItem(SearchHit(h.videoId, h.title, h.channel, dur), posMs, System.currentTimeMillis()))
        val arr = JSONArray()
        list.take(MAX).forEach { arr.put(JSONObject().put("i", it.hit.videoId).put("t", it.hit.title).put("c", it.hit.channel).put("d", it.hit.durationSec).put("p", it.posMs).put("ts", it.ts)) }
        sp.edit().putString("resume", arr.toString()).apply()
    }
}

/** Co cho ca tien trinh: Old tu phat ngau nhien 1 lan moi lan mo app (Activity bi tao lai thi khong phat lai). */
object OldAuto {
    @Volatile var done = false
}
