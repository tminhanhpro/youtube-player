package vn.savify.karaoke

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Dang nhap Google bang ma (theo spec js/login.js v72), nhieu tai khoan. Token ma hoa bang Android Keystore.
 * Dung cap client cong khai cua YouTube TV: trai dieu khoan YouTube, chi nen dung tai khoan phu.
 * Cac ham mang CHAN luong: chi goi tu luong nen.
 */
object GoogleAccount {
    private const val BASE = "https://www.youtube.com/o/oauth2/"
    private const val CLIENT_ID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com"
    private const val CLIENT_SECRET = "SboVhoG9s0rNafixCSGGKXAT"
    private const val SCOPE = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube"
    private const val KEY_ALIAS = "kx_gg"

    class Account(
        var name: String, var byline: String, var access: String, var refresh: String, var exp: Long,
        /** Google da tu choi han refresh token: phai dang nhap lai. */
        var dead: Boolean = false,
        val uid: String = UUID.randomUUID().toString()
    )

    class Code(val deviceCode: String, val userCode: String, val url: String, val intervalSec: Long, val expiresSec: Long)

    /** Ket qua 1 lan hoi token. */
    sealed class Poll {
        object Pending : Poll()
        object SlowDown : Poll()
        class Done(val account: Account) : Poll()
        class Failed(val error: String) : Poll()
    }

    private val lock = Any()
    private var sp: SharedPreferences? = null
    private val list = ArrayList<Account>()
    private var cur = 0

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        synchronized(lock) {
            if (sp != null) return
            val p = ctx.applicationContext.getSharedPreferences("kx_gg", Context.MODE_PRIVATE)
            sp = p
            try {
                val j = JSONObject(decrypt(p.getString("data", null) ?: return))
                cur = j.optInt("cur")
                val a = j.getJSONArray("list")
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    list.add(Account(o.optString("name"), o.optString("byline"), o.optString("access"),
                        o.optString("refresh"), o.optLong("exp"), o.optBoolean("dead"), o.optString("uid")))
                }
            } catch (e: Exception) {
                CrashLog.soft("GG-LOAD", e)
            }
        }
    }

    // ---- ma hoa

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    private fun encrypt(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(s: String): String {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        return String(c.doFinal(b, 12, b.size - 12))
    }

    private fun saveLocked() {
        val a = JSONArray()
        for (x in list) a.put(JSONObject().put("name", x.name).put("byline", x.byline).put("access", x.access)
            .put("refresh", x.refresh).put("exp", x.exp).put("dead", x.dead).put("uid", x.uid))
        try {
            sp?.edit()?.putString("data", encrypt(JSONObject().put("cur", cur).put("list", a).toString()))?.apply()
        } catch (e: Exception) {   // Keystore loi: giu trong bo nho, khong luu token dang chu thuong
            CrashLog.soft("GG-SAVE", e)
        }
    }

    // ---- tai khoan

    fun accounts(): List<Account> = synchronized(lock) { ArrayList(list) }
    fun current(): Account? = synchronized(lock) { list.getOrNull(cur) }

    fun select(uid: String) = synchronized(lock) {
        val i = list.indexOfFirst { it.uid == uid }
        if (i >= 0) { cur = i; saveLocked() }
    }

    /** Xoa tai khoan dang dung khoi may va thu hoi quyen phia Google (khong duoc thi thoi). */
    fun logout() {
        val a = synchronized(lock) {
            val x = list.getOrNull(cur) ?: return
            list.remove(x)
            cur = 0
            saveLocked()
            x
        }
        try {
            val body = FormBody.Builder().add("token", a.refresh).build()
            http.newCall(Request.Builder().url("https://oauth2.googleapis.com/revoke").post(body).build()).execute().close()
        } catch (e: Exception) {
            CrashLog.soft("GG-REVOKE", e)
        }
    }

    var historyEnabled: Boolean
        get() = sp?.getBoolean("hist_on", true) ?: true
        set(v) { sp?.edit()?.putBoolean("hist_on", v)?.apply() }

    // ---- OAuth

    /** Google tra loi loi OAuth bang ma HTTP 4xx kem JSON, nen doc than bai ca khi loi. */
    private fun post(path: String, body: JSONObject): JSONObject {
        val rq = Request.Builder().url(BASE + path)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", TvFallback.UA)
            .build()
        http.newCall(rq).execute().use { r ->
            val t = r.body?.string().orEmpty()
            return try { JSONObject(t) } catch (e: Exception) { throw IOException("HTTP " + r.code) }
        }
    }

    fun requestCode(): Code {
        val j = post("device/code", JSONObject().put("client_id", CLIENT_ID).put("scope", SCOPE)
            .put("device_id", UUID.randomUUID().toString()).put("device_model", "ytlr::"))
        val dc = j.optString("device_code")
        if (dc.isEmpty()) throw IOException(j.optString("error", "device/code"))
        return Code(dc, j.optString("user_code"), j.optString("verification_url", "https://www.youtube.com/activate"),
            j.optLong("interval", 5).coerceAtLeast(1), j.optLong("expires_in", 900))
    }

    fun poll(code: Code): Poll {
        val j = post("token", JSONObject().put("client_id", CLIENT_ID).put("client_secret", CLIENT_SECRET)
            .put("code", code.deviceCode).put("grant_type", "http://oauth.net/grant_type/device/1.0"))
        val access = j.optString("access_token")
        if (access.isEmpty()) return when (val e = j.optString("error")) {
            "authorization_pending" -> Poll.Pending
            "slow_down" -> Poll.SlowDown
            else -> Poll.Failed(e.ifEmpty { "unknown" })
        }
        val a = Account("", "", access, j.optString("refresh_token"),
            System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
        try {
            YtAccountApi.accountName(access)?.let { a.name = it.first; a.byline = it.second }
        } catch (e: Exception) {
            CrashLog.soft("GG-NAME", e)
        }
        synchronized(lock) {
            if (a.name.isEmpty()) a.name = "Tài khoản ${list.size + 1}"
            // Chi gop khi trung CA ten lan dong phu (email / ten kenh); thieu dong phu thi khong gop
            val i = list.indexOfFirst { a.byline.isNotEmpty() && it.name == a.name && it.byline == a.byline }
            if (i >= 0) list[i] = a else list.add(a)
            cur = if (i >= 0) i else list.size - 1
            saveLocked()
        }
        return Poll.Done(a)
    }

    /** Access token con han (tu lam moi). Chuoi rong neu chua dang nhap hoac lam moi that bai. */
    fun token(): String {
        val a = current() ?: return ""
        if (a.dead) return ""
        if (a.exp - System.currentTimeMillis() > 60_000) return a.access
        return try {
            val j = post("token", JSONObject().put("client_id", CLIENT_ID).put("client_secret", CLIENT_SECRET)
                .put("refresh_token", a.refresh).put("grant_type", "refresh_token"))
            val t = j.optString("access_token")
            synchronized(lock) {
                if (t.isNotEmpty()) {
                    a.access = t
                    a.exp = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000
                    saveLocked()
                } else if (j.optString("error") == "invalid_grant") {
                    a.dead = true
                    saveLocked()
                }
            }
            t
        } catch (e: Exception) {
            CrashLog.soft("GG-REFRESH", e)
            ""
        }
    }
}
