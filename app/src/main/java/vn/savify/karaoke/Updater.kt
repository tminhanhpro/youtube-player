package vn.savify.karaoke

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import okhttp3.ConnectionPool
import okhttp3.Protocol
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
    const val REPO = "bichvo1964/youtube-player-android"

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

    /** Ban da bam "Bo qua": chi nho trong LAN MO APP NAY (de khong nhac lai moi 10 phut). Mo app lan sau van thong bao. */
    @Volatile private var skippedMinor = 0

    /** Goi khi mo app (Activity onCreate): xoa "Bo qua" cu de lan mo nay con thong bao ban moi. */
    fun resetSkip(ctx: Context) {
        skippedMinor = 0
        try { ctx.getSharedPreferences("updater", Context.MODE_PRIVATE).edit().remove("skip").apply() } catch (e: Throwable) {}
    }

    /** Tu kiem tra (goi luc mo app va moi 10 phut): chi bao khi co ban moi va chua bam "Bo qua" ban do trong lan mo app nay. */
    fun autoCheck(ctx: Context, onAvailable: (Info) -> Unit) {
        check(ctx) { r ->
            if (r is Result.Available && skippedMinor != r.info.minor) onAvailable(r.info)
        }
    }

    fun skipVersion(ctx: Context, minor: Int) {
        skippedMinor = minor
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

    private const val UA = "YoutubePlayer-Updater"
    private const val PARTS = 4

    /**
     * Tai APK ve bo nho tam, NHANH: chia file thanh 4 phan tai song song (4 ket noi HTTP/1.1 rieng).
     * May chu khong ho tro Range thi tai 1 luong nhu cu. onProgress(percent, -1 = chua biet) va onDone(file hoac null kem ly do)
     * chay tren luong giao dien.
     */
    fun download(ctx: Context, url: String, onProgress: (Int) -> Unit, onDone: (File?, String) -> Unit) {
        cancelled = false
        Thread {
            var out: File? = null
            var err = ""
            try {
                val f = apkFile(ctx)
                f.delete()
                // moi luong 1 ket noi TCP rieng (HTTP/1.1, pool rieng) -> khong bi gop chung 1 ket noi HTTP/2
                val dl = http.newBuilder()
                    .protocols(listOf(Protocol.HTTP_1_1))
                    .connectionPool(ConnectionPool(PARTS + 1, 1, TimeUnit.MINUTES))
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build()

                // 1) Xin 1 byte dau de biet kich thuoc that + dia chi sau chuyen huong + co ho tro Range khong
                var finalUrl = url
                var total = -1L
                var ranged = false
                dl.newCall(Request.Builder().url(url).header("Range", "bytes=0-0").header("User-Agent", UA).build()).execute().use { r ->
                    finalUrl = r.request.url.toString()
                    if (r.code == 206) {
                        total = (r.header("Content-Range") ?: "").substringAfterLast('/').toLongOrNull() ?: -1L
                        ranged = total > 0
                    } else if (r.isSuccessful) {
                        total = r.body?.contentLength() ?: -1L
                    } else {
                        err = "Tải lỗi ${r.code}"
                    }
                }

                if (err.isEmpty()) {
                    val got = AtomicLong(0)
                    var lastPct = -2
                    fun report() {
                        val pct = if (total > 0) (got.get() * 100 / total).toInt().coerceAtMost(100) else -1
                        if (pct != lastPct) { lastPct = pct; ui.post { onProgress(pct) } }
                    }

                    if (ranged && total > 2_000_000L) {
                        // 2a) tai song song
                        RandomAccessFile(f, "rw").use { it.setLength(total) }
                        val chunk = total / PARTS
                        val results = Array(PARTS) { "" }
                        val threads = (0 until PARTS).map { i ->
                            val a = i * chunk
                            val b = if (i == PARTS - 1) total - 1 else (i + 1) * chunk - 1
                            Thread {
                                results[i] = fetchRange(dl, finalUrl, f, a, b, got)
                            }.also { it.start() }
                        }
                        while (threads.any { it.isAlive }) {
                            Thread.sleep(150)
                            report()
                        }
                        report()
                        err = if (cancelled) "Đã hủy" else results.firstOrNull { it.isNotEmpty() } ?: ""
                    } else {
                        // 2b) may chu khong ho tro Range: tai 1 luong
                        val rq = Request.Builder().url(finalUrl).header("User-Agent", UA).build()
                        dl.newCall(rq).execute().use { resp ->
                            if (!resp.isSuccessful) { err = "Tải lỗi ${resp.code}"; return@use }
                            val body = resp.body ?: run { err = "Tải lỗi"; return@use }
                            val len = body.contentLength()
                            if (len > 0) total = len
                            body.byteStream().use { inp ->
                                f.outputStream().use { o ->
                                    val buf = ByteArray(256 * 1024)
                                    while (true) {
                                        if (cancelled) { err = "Đã hủy"; break }
                                        val n = inp.read(buf)
                                        if (n < 0) break
                                        o.write(buf, 0, n)
                                        got.addAndGet(n.toLong())
                                        report()
                                    }
                                }
                            }
                        }
                    }

                    if (err.isNotEmpty()) {
                        f.delete()
                    } else {
                        // File APK la file zip: bat dau bang "PK"; qua nho / sai kich thuoc = tai hong
                        val head = f.inputStream().use { val b = ByteArray(2); it.read(b); b }
                        if (f.length() < 1_000_000 || (total > 0 && f.length() != total) ||
                            head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()
                        ) {
                            err = "File tải về không hợp lệ"
                            f.delete()
                        } else {
                            out = f
                        }
                    }
                }
            } catch (e: Throwable) {
                err = "Tải thất bại, kiểm tra mạng"
            }
            val res = out
            ui.post { onDone(res, err) }
        }.start()
    }

    /** Tai doan [a..b] cua file ve dung vi tri; loi mang thi thu lai tu cho dang do (toi da 3 lan). Tra "" neu xong. */
    private fun fetchRange(dl: OkHttpClient, url: String, f: File, a: Long, b: Long, got: AtomicLong): String {
        var pos = a
        var tries = 0
        while (pos <= b && !cancelled) {
            try {
                val rq = Request.Builder().url(url).header("Range", "bytes=$pos-$b").header("User-Agent", UA).build()
                dl.newCall(rq).execute().use { r ->
                    if (r.code != 206) throw java.io.IOException("HTTP ${r.code}")
                    val body = r.body ?: throw java.io.IOException("no body")
                    RandomAccessFile(f, "rw").use { raf ->
                        raf.seek(pos)
                        body.byteStream().use { inp ->
                            val buf = ByteArray(256 * 1024)
                            while (pos <= b) {
                                if (cancelled) return@use
                                val n = inp.read(buf)
                                if (n < 0) break
                                raf.write(buf, 0, n)
                                pos += n
                                got.addAndGet(n.toLong())
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                if (++tries > 3) return "Tải thất bại, kiểm tra mạng"
                try { Thread.sleep(600) } catch (ie: InterruptedException) {}
            }
        }
        return if (cancelled) "Đã hủy" else ""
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
