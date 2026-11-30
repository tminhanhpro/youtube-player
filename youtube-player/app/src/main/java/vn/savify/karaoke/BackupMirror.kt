package vn.savify.karaoke

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Ban sao backup Yeu thich ra thu muc cong cong "Tai xuong/YoutubePlayer-Backup" de CON KHI GO APP.
 *  - Android 10+ (API 29+): ghi/doc qua MediaStore Downloads, khong can cap quyen ghi.
 *  - Android 9 tro xuong: ghi thang file, can quyen luu tru (app se xin).
 * Ten file: yt-fav-<ngay gio>_<so danh sach phat>_<so video>_<so kenh>.json (noi dung giong file backup trong app).
 */
object BackupMirror {
    private const val FOLDER = "YoutubePlayer-Backup"
    const val PREFIX = "yt-fav-"
    private const val MAX_BYTES = 8L * 1024 * 1024

    fun nameOf(i: FavBackupInfo) = "$PREFIX${i.ts}_${i.pls}_${i.vids}_${i.chs}.json"

    /** Co the ghi ra Tai xuong ngay luc nay khong (Android 10+ luon duoc; cu hon thi can quyen). */
    fun canWrite(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 ||
            ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun legacyDir() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)

    @android.annotation.TargetApi(29)
    private fun mediaUri(ctx: Context, name: String): Uri? {
        val proj = arrayOf(MediaStore.Downloads._ID)
        val sel = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?"
        ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, arrayOf("Download/$FOLDER%", name), null)?.use { c ->
            if (c.moveToFirst()) return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
        }
        return null
    }

    /** Ghi 1 file; da co file cung ten thi coi nhu xong. */
    fun write(ctx: Context, name: String, json: String): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                if (mediaUri(ctx, name) != null) return true
                val cv = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download/$FOLDER")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return false
                val os = ctx.contentResolver.openOutputStream(uri) ?: return false
                os.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                return true
            }
            if (!canWrite(ctx)) return false
            val d = legacyDir()
            d.mkdirs()
            val f = File(d, name)
            if (f.exists()) return true
            f.writeText(json, Charsets.UTF_8)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    fun delete(ctx: Context, name: String) {
        try {
            if (Build.VERSION.SDK_INT >= 29) mediaUri(ctx, name)?.let { ctx.contentResolver.delete(it, null, null) }
        } catch (e: Exception) {
        }
        try {
            File(legacyDir(), name).delete()
        } catch (e: Exception) {
        }
    }

    /** Doc cac file backup ngoai (ten, noi dung). Doc duoc gi tuy phien ban Android; loi thi bo qua. */
    fun readAll(ctx: Context): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val proj = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE)
                val sel = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
                ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, arrayOf("Download/$FOLDER%", "$PREFIX%"), null)?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(1) ?: continue
                        if (c.getLong(2) > MAX_BYTES || out.containsKey(name)) continue
                        val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                        try {
                            val txt = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: continue
                            out[name] = txt
                        } catch (e: Exception) {
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }
        try {
            legacyDir().listFiles()?.forEach { f ->
                if (f.isFile && f.name.startsWith(PREFIX) && f.name.endsWith(".json") && f.length() <= MAX_BYTES && !out.containsKey(f.name)) {
                    try { out[f.name] = f.readText(Charsets.UTF_8) } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) {
        }
        return out.toList()
    }
}
