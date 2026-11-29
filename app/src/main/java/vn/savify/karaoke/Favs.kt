package vn.savify.karaoke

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
