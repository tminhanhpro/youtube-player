package vn.savify.karaoke

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Tu cap nhat tu GitHub Releases.
 * Workflow "Build APK" tao release tag v1.N kem file .apk; ban dang chay co versionName "1.N".
 * Co ban moi khi N (tren GitHub) > N (dang cai).
 */
object Updater {
    const val REPO = "tminhanhpro/youtube-player"
    private const val AUTO_CHECK_EVERY_MS = 6L * 60 * 60 * 1000   // tu kiem tra toi da 6 gio/lan

    class Info(val tag: String, val minor: Int, val apkUrl: String?, val pageUrl: String, val notes: String)

    sealed class Result {
        object UpToDate : Result()
        class Available(val info: Info) : Result()
        class Failed(val reason: String) : Result()
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val ui = Handler(Looper.getMainLooper())

    /** So phien ban dang cai: "1.12" -> 12 (0 neu khong doc duoc). */
    fun currentMinor(ctx: Context): Int = try {
        val name = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        parseMinor(name)
    } catch (e: Throwable) { 0 }

    fun currentName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (e: Throwable) { "?" }

    private fun parseMinor(v: String): Int =
        Regex("""(\d+)\.(\d+)""").find(v)?.groupValues?.get(2)?.toIntOrNull() ?: 0

    /** Kiem tra o luong nen, tra ket qua ve luong giao dien. */
    fun check(ctx: Context, onResult: (Result) -> Unit) {
        val cur = currentMinor(ctx)
        Thread {
            val r: Result = try {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$REPO/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "YoutubePlayer-Updater")
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.code == 404) return@use Result.Failed("Chưa có bản phát hành nào trên GitHub")
                    if (!resp.isSuccessful) return@use Result.Failed("GitHub trả lỗi ${resp.code}")
                    val j = JSONObject(resp.body?.string() ?: "")
                    val tag = j.optString("tag_name")
                    val minor = parseMinor(tag)
                    var apk: String? = null
                    val assets = j.optJSONArray("assets")
                    if (assets != null) for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".apk", true)) { apk = a.optString("browser_download_url"); break }
                    }
                    if (minor > cur) Result.Available(Info(tag, minor, apk, j.optString("html_url"), j.optString("body")))
                    else Result.UpToDate
                }
            } catch (e: Throwable) {
                Result.Failed("Không kết nối được GitHub")
            }
            ui.post { onResult(r) }
        }.start()
    }

    /** Dung khi mo app: chi hoi toi da moi 6 gio va chi bao khi co ban moi. */
    fun autoCheck(ctx: Context, onAvailable: (Info) -> Unit) {
        val sp = ctx.getSharedPreferences("updater", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong("last", 0L) < AUTO_CHECK_EVERY_MS) return
        check(ctx) { r ->
            if (r !is Result.Failed) sp.edit().putLong("last", now).apply()
            if (r is Result.Available && sp.getInt("skip", 0) != r.info.minor) onAvailable(r.info)
        }
    }

    fun skipVersion(ctx: Context, minor: Int) {
        ctx.getSharedPreferences("updater", Context.MODE_PRIVATE).edit().putInt("skip", minor).apply()
    }

    // ------------------------------------------------------------------ tai + cai dat

    @Volatile private var cancelled = false
    fun cancelDownload() { cancelled = true }

    private fun apkFile(ctx: Context) = File(File(ctx.cacheDir, "updates").apply { mkdirs() }, "youtube-player.apk")

    /** Xoa file APK cu (goi luc mo app, sau khi da cap nhat xong). */
    fun cleanup(ctx: Context) {
        try { File(ctx.cacheDir, "updates").listFiles()?.forEach { it.delete() } } catch (e: Throwable) {}
    }

    /** Android 8+: moi app phai duoc nguoi dung cho phep "Cai ung dung khong ro nguon". */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Mo man hinh cap quyen cai ung dung cho chinh app nay. */
    fun openInstallPermission(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /**
     * Tai APK ve bo nho tam. onProgress(percent -1 = chua biet) va onDone(file hoac null kem ly do) chay tren luong giao dien.
     */
    fun download(ctx: Context, url: String, onProgress: (Int) -> Unit, onDone: (File?, String) -> Unit) {
        cancelled = false
        Thread {
            var out: File? = null
            var err = ""
            try {
                val f = apkFile(ctx)
                f.delete()
                val req = Request.Builder().url(url).header("User-Agent", "YoutubePlayer-Updater").build()
                val dl = http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
                dl.newCall(req).execute().use dlResp@{ resp ->
                    if (!resp.isSuccessful) { err = "Tải lỗi ${resp.code}"; return@dlResp }
                    val body = resp.body ?: run { err = "Tải lỗi"; return@dlResp }
                    val total = body.contentLength()
                    var got = 0L
                    var lastPct = -2
                    body.byteStream().use { inp ->
                        f.outputStream().use { o ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (cancelled) { err = "Đã hủy"; break }
                                val n = inp.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                                got += n
                                val pct = if (total > 0) (got * 100 / total).toInt() else -1
                                if (pct != lastPct) { lastPct = pct; ui.post { onProgress(pct) } }
                            }
                        }
                    }
                    if (err.isNotEmpty()) { f.delete(); return@dlResp }
                    // File APK la file zip: bat dau bang "PK"; qua nho = tai hong
                    val head = f.inputStream().use { val b = ByteArray(2); it.read(b); b }
                    if (f.length() < 1_000_000 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
                        err = "File tải về không hợp lệ"; f.delete(); return@dlResp
                    }
                    out = f
                }
            } catch (e: Throwable) {
                err = "Tải thất bại, kiểm tra mạng"
            }
            val res = out
            ui.post { onDone(res, err) }
        }.start()
    }

    /** Mo trinh cai dat cua Android. Du lieu (Yeu thich, backup) duoc giu vi cung applicationId + cung khoa ky. */
    fun install(ctx: Context, apk: File): Boolean = try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updater", apk)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: Throwable) { false }
}
