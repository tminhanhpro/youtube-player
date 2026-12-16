package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences

class Settings(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** AUTO | EXOPLAYER | IFRAME */
    var backend: String
        get() = sp.getString("backend", "AUTO") ?: "AUTO"
        set(v) { sp.edit().putString("backend", v).apply() }

    var maxHeight: Int
        get() = sp.getInt("maxHeight", 1080)
        set(v) { sp.edit().putInt("maxHeight", v).apply() }

    /** ALWAYS | LAST_30S | OFF */
    var tickerMode: String
        get() = sp.getString("tickerMode", "ALWAYS") ?: "ALWAYS"
        set(v) { sp.edit().putString("tickerMode", v).apply() }

    var tickerSpeed: Int
        get() = sp.getInt("tickerSpeed", 80)
        set(v) { sp.edit().putInt("tickerSpeed", v).apply() }

    var seedAutoplay: Boolean
        get() = sp.getBoolean("seedAutoplay", true)
        set(v) { sp.edit().putBoolean("seedAutoplay", v).apply() }

    var restoreQueue: Boolean
        get() = sp.getBoolean("restoreQueue", true)
        set(v) { sp.edit().putBoolean("restoreQueue", v).apply() }

    /** vi | en : language of the TV labels */
    var tvLang: String
        get() = sp.getString("tvLang", "vi") ?: "vi"
        set(v) { sp.edit().putString("tvLang", v).apply() }

    /** So bai tren moi hang o luoi ket qua: 1 den 4 (mac dinh 2) */
    var gridCols: Int
        get() = sp.getInt("gridCols", 2).coerceIn(1, 4)
        set(v) { sp.edit().putInt("gridCols", v.coerceIn(1, 4)).apply() }

    /** Kieu tai ve: "video" (hinh + tieng) | "audio" (chi tieng m4a) */
    var dlMode: String
        get() = sp.getString("dlMode", "video") ?: "video"
        set(v) { sp.edit().putString("dlMode", v).apply() }

    /** Chat luong video khi tai ve (chieu cao toi da): 360 | 720 | 1080 | 9999 = cao nhat co the */
    var dlHeight: Int
        get() = sp.getInt("dlHeight", 720)
        set(v) { sp.edit().putInt("dlHeight", v).apply() }

    /** So giay khong bam remote thi tu phong to video: 3..60; 0 = tat tu phong to (mac dinh 5) */
    var fullscreenSec: Int
        get() = sp.getInt("fullscreenSec", 5).coerceIn(0, 120)
        set(v) { sp.edit().putInt("fullscreenSec", v.coerceIn(0, 120)).apply() }

    /** Giong fullscreenSec nhung rieng cho che do YOUTUBE (doc lap voi MUSIC); mac dinh lay theo gia tri cu. */
    var fullscreenSecYt: Int
        get() = sp.getInt("fullscreenSecYt", sp.getInt("fullscreenSec", 5)).coerceIn(0, 120)
        set(v) { sp.edit().putInt("fullscreenSecYt", v.coerceIn(0, 120)).apply() }

    /** An ma QR tren TV (danh muc am nhac tu day len) */
    var qrHidden: Boolean
        get() = sp.getBoolean("qrHidden", false)
        set(v) { sp.edit().putBoolean("qrHidden", v).apply() }

    /** Giao dien: true = toi (mac dinh), false = sang */
    var darkUi: Boolean
        get() = sp.getBoolean("darkUi", true)
        set(v) { sp.edit().putBoolean("darkUi", v).apply() }

    /** true = tat han phu de (CC) khi phat video (mac dinh TAT phu de) */
    var subsOff: Boolean
        get() = sp.getBoolean("subsOff", true)
        set(v) { sp.edit().putBoolean("subsOff", v).apply() }

    /** Cua so Cai dat: true = xep 2 cot (mac dinh), false = 1 cot */
    var settingsTwoCols: Boolean
        get() = sp.getBoolean("settingsTwoCols", true)
        set(v) { sp.edit().putBoolean("settingsTwoCols", v).apply() }

    /** Che do giao dien: "music" (Music + Karaoke, mac dinh) | "yt" (YouTube). Nho theo lua chon cua nguoi dung. */
    /** Che do Old cua STUBE (cho nguoi lon tuoi): chu to, it chip, kenh ghim. Luu theo may. */
    var ytOld: Boolean
        get() = sp.getBoolean("ytOld", false)
        set(v) { sp.edit().putBoolean("ytOld", v).apply() }
    /** So o moi hang luoi video trong STUBE (2..5). */
    var ytGridCols: Int
        get() = sp.getInt("ytGridCols", 4).coerceIn(2, 5)
        set(v) { sp.edit().putInt("ytGridCols", v.coerceIn(2, 5)).apply() }

    var uiMode: String
        get() = sp.getString("uiMode", "music") ?: "music"
        set(v) { sp.edit().putString("uiMode", v).apply() }

    /** Chu ky tu dong dong bo (giay): 30 | 60 (mac dinh) | 120 | 300 | 600 | 1800 */
    var syncSec: Int
        get() = sp.getInt("syncSec", 60).coerceIn(15, 3600)
        set(v) { sp.edit().putInt("syncSec", v.coerceIn(15, 3600)).apply() }

    var token: String
        get() {
            val t = sp.getString("token", null)
            if (t != null) return t
            val n = Util.newToken()
            sp.edit().putString("token", n).apply()
            return n
        }
        set(v) { sp.edit().putString("token", v).apply() }
}
