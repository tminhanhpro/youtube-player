package vn.savify.karaoke

import android.content.SharedPreferences
import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

/** Ket qua doc file Takeout (chua ghi vao may). */
class TakeoutResult {
    val watch = LinkedHashMap<String, HistEntry>()   // lich su xem YouTube thuong
    val music = LinkedHashMap<String, HistEntry>()   // lich su YouTube Music
    val queries = ArrayList<String>()                // cum tu da tim (moi nhat truoc)
    val subs = ArrayList<SubChannel>()               // kenh da dang ky
}

/**
 * Doc du lieu xuat tu Google Takeout (takeout.google.com -> YouTube va YouTube Music).
 * Chap nhan: file .zip nguyen ban, hoac tung file lich su (.json / .html) va subscriptions.csv.
 * Ten file trong Takeout bi dich theo ngon ngu, nen app nhan dang theo NOI DUNG chu khong theo ten file.
 * Doc kieu streaming de file lich su hang chuc MB cung khong het bo nho tren TV box.
 */
object Takeout {
    private val VID = Regex("[?&]v=([A-Za-z0-9_-]{11})")
    private val SUBID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val CHID = Regex("youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})")
    private val SEARCHQ = Regex("[?&]search_query=([^&]+)")
    private val PREFIX = Regex("^(Watched|Listened to|Đã xem|Đã nghe|Đã phát)\\s+", RegexOption.IGNORE_CASE)
    private val HTML_ITEM = Regex(
        "<a href=\"https://www\\.youtube\\.com/watch\\?v=([A-Za-z0-9_-]{11})[^\"]*\">([^<]*)</a>(?:<br>)?" +
            "(?:<a href=\"https://www\\.youtube\\.com/channel/[^\"]*\">([^<]*)</a>)?"
    )
    private const val MAX_ENTRIES = 3000
    private const val MAX_QUERIES = 400

    /** [name] chi dung de doan loai file (duoi .zip/.json/.csv/.html). Khong dong [input]. */
    fun parse(name: String, input: InputStream, res: TakeoutResult) {
        val ins = BufferedInputStream(input, 64 * 1024)
        ins.mark(256)
        val head = ByteArray(128)
        val n = ins.read(head).coerceAtLeast(0)
        ins.reset()
        val isZip = n >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
        if (isZip) {
            parseZip(ins, res)
            return
        }
        val nm = name.lowercase()
        val kind = when {
            nm.endsWith(".json") -> "json"
            nm.endsWith(".csv") -> "csv"
            nm.endsWith(".html") || nm.endsWith(".htm") -> "html"
            else -> sniff(head, n)
        }
        parseKind(kind, ins, res)
    }

    private fun sniff(head: ByteArray, n: Int): String {
        var i = 0
        // bo BOM UTF-8 va khoang trang dau file
        while (i < n) {
            val b = head[i].toInt() and 0xFF
            if (b == 0xEF || b == 0xBB || b == 0xBF || b == 0x20 || b == 0x0A || b == 0x0D || b == 0x09) i++ else break
        }
        if (i >= n) return "csv"
        return when ((head[i].toInt() and 0xFF).toChar()) {
            '[' -> "json"
            '<' -> "html"
            else -> "csv"
        }
    }

    private fun parseKind(kind: String, ins: InputStream, res: TakeoutResult) {
        when (kind) {
            "json" -> parseJson(ins, res)
            "csv" -> parseCsv(ins, res)
            "html" -> parseHtml(ins, res)
        }
    }

    private fun parseZip(ins: InputStream, res: TakeoutResult) {
        val zis = ZipInputStream(ins)
        var e = zis.nextEntry
        while (e != null) {
            if (!e.isDirectory) {
                val nm = e.name.lowercase()
                val kind = when {
                    nm.endsWith(".json") -> "json"
                    nm.endsWith(".csv") -> "csv"
                    nm.endsWith(".html") || nm.endsWith(".htm") -> "html"
                    else -> ""
                }
                if (kind.isNotEmpty()) {
                    try {
                        parseKind(kind, zis, res)
                    } catch (ex: Exception) {
                        // 1 file hong thi bo qua, doc tiep cac file khac
                    }
                }
            }
            try { zis.closeEntry() } catch (ex: Exception) { }
            e = zis.nextEntry
        }
    }

    // ------------------------------------------------------------------ JSON (lich su xem / lich su tim kiem)

    private fun strOrSkip(r: JsonReader): String =
        if (r.peek() == JsonToken.STRING) r.nextString() else { r.skipValue(); "" }

    private fun parseJson(ins: InputStream, res: TakeoutResult) {
        val r = JsonReader(InputStreamReader(ins, Charsets.UTF_8))
        r.isLenient = true
        if (r.peek() != JsonToken.BEGIN_ARRAY) return
        r.beginArray()
        var idx = 0
        while (r.hasNext()) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) {
                r.skipValue()
                continue
            }
            readItem(r, res, idx)
            idx++
        }
        // khong dong reader: luong co the dung chung (zip)
    }

    private fun readItem(r: JsonReader, res: TakeoutResult, idx: Int) {
        var header = ""
        var title = ""
        var url = ""
        var time = ""
        var chName = ""
        var hasDetails = false
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "header" -> header = strOrSkip(r)
                "title" -> title = strOrSkip(r)
                "titleUrl" -> url = strOrSkip(r)
                "time" -> time = strOrSkip(r)
                "subtitles" -> {
                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        var first = true
                        while (r.hasNext()) {
                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                r.beginObject()
                                var nm = ""
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "name" -> nm = strOrSkip(r)
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                                if (first) {
                                    chName = nm
                                    first = false
                                }
                            } else r.skipValue()
                        }
                        r.endArray()
                    } else r.skipValue()
                }
                "details" -> {
                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        if (r.hasNext()) hasDetails = true // "From Google Ads" = quang cao
                        while (r.hasNext()) r.skipValue()
                        r.endArray()
                    } else r.skipValue()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (hasDetails || url.isEmpty()) return

        val vm = VID.find(url)
        if (vm != null && url.contains("watch")) {
            val id = vm.groupValues[1]
            val t = PREFIX.replaceFirst(title.trim(), "").trim()
            if (t.isEmpty() || t.startsWith("http")) return // video da bi xoa: chi con link
            val ts = parseTime(time, idx)
            val target = if (header.contains("Music", true)) res.music else res.watch
            val old = target[id]
            if (old == null) {
                target[id] = HistEntry(id, t.take(200), chName.take(100), 0, 0, 1, ts)
            } else {
                old.imp += 1
                if (ts > old.last) old.last = ts
            }
        } else if (url.contains("search_query=")) {
            val m = SEARCHQ.find(url) ?: return
            val q = try {
                java.net.URLDecoder.decode(m.groupValues[1], "UTF-8").trim()
            } catch (e: Exception) {
                ""
            }
            if (q.isNotEmpty() && res.queries.size < MAX_QUERIES && res.queries.none { it.equals(q, true) }) res.queries.add(q)
        }
    }

    private fun parseTime(s: String, idx: Int): Long {
        if (s.isNotEmpty()) {
            try {
                return java.time.Instant.parse(s).toEpochMilli()
            } catch (e: Exception) {
            }
        }
        // khong doc duoc gio: giu thu tu trong file (file Takeout xep moi nhat truoc)
        return System.currentTimeMillis() - 31_536_000_000L - idx * 1000L
    }

    // ------------------------------------------------------------------ CSV (subscriptions.csv)

    private fun splitCsv(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (q) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else q = false
                } else sb.append(ch)
            } else {
                when (ch) {
                    '"' -> q = true
                    ',' -> { out.add(sb.toString()); sb.setLength(0) }
                    else -> sb.append(ch)
                }
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    private fun parseCsv(ins: InputStream, res: TakeoutResult) {
        val br = BufferedReader(InputStreamReader(ins, Charsets.UTF_8))
        var line = br.readLine()
        var n = 0
        while (line != null && n < 20000) {
            n++
            val cols = splitCsv(line)
            if (cols.size >= 3) {
                val id0 = cols[0].trim().removePrefix("\uFEFF")
                val id = if (SUBID.matches(id0)) id0 else CHID.find(cols[1])?.groupValues?.get(1)
                val name = cols[2].trim()
                if (id != null && name.isNotEmpty() && res.subs.none { it.id == id }) res.subs.add(SubChannel(name.take(100), id))
            }
            line = br.readLine()
        }
    }

    // ------------------------------------------------------------------ HTML (lich su xem dang .html)

    private fun unescape(s: String): String {
        if (!s.contains('&')) return s
        return try {
            android.text.Html.fromHtml(s, 0).toString()
        } catch (e: Exception) {
            s
        }
    }

    private fun parseHtml(ins: InputStream, res: TakeoutResult) {
        val rd = InputStreamReader(ins, Charsets.UTF_8)
        val buf = CharArray(16384)
        val sb = StringBuilder()
        var idx = 0
        while (true) {
            val n = rd.read(buf)
            if (n < 0) break
            sb.append(buf, 0, n)
            idx = drainHtml(sb, res, idx, false)
        }
        drainHtml(sb, res, idx, true)
    }

    private fun drainHtml(sb: StringBuilder, res: TakeoutResult, start: Int, last: Boolean): Int {
        var idx = start
        val s = sb.toString()
        var endPos = 0
        var m = HTML_ITEM.find(s)
        while (m != null) {
            // gan cuoi bo dem va chua het file: cho doc them de khong cat doi mot muc
            if (!last && m.range.last + 1 > s.length - 600) break
            val id = m.groupValues[1]
            val t = unescape(m.groupValues[2]).trim()
            val ch = unescape(m.groupValues[3]).trim()
            if (t.isNotEmpty() && !t.startsWith("http")) {
                val ts = System.currentTimeMillis() - 31_536_000_000L - idx * 1000L
                val old = res.watch[id]
                if (old == null) res.watch[id] = HistEntry(id, t.take(200), ch.take(100), 0, 0, 1, ts) else old.imp += 1
            }
            idx++
            endPos = m.range.last + 1
            m = m.next()
        }
        val cut = if (endPos > 0) endPos else maxOf(0, s.length - 1200)
        sb.delete(0, cut)
        return idx
    }

    // ------------------------------------------------------------------ ghi vao may

    class Summary(val message: String, val videos: Int, val queries: Int, val subs: Int)

    /** Ghi ket qua vao lich su nghe / lich su tim kiem / kenh dang ky. Goi tu luong IO. */
    fun apply(sp: SharedPreferences, res: TakeoutResult): Summary {
        val useMusic = res.music.isNotEmpty()
        val src = if (useMusic) res.music else res.watch
        val list = ArrayList<HistEntry>(src.values)
        list.sortWith(compareByDescending<HistEntry> { it.imp }.thenByDescending { it.last })
        val keep = if (list.size > MAX_ENTRIES) ArrayList(list.subList(0, MAX_ENTRIES)) else list
        if (keep.isNotEmpty()) PlayHistory.importEntries(keep)
        val q = if (res.queries.isNotEmpty()) SearchHistory.addOlder(sp, res.queries) else 0
        val s = if (res.subs.isNotEmpty()) Subs.merge(sp, res.subs) else 0

        val parts = ArrayList<String>()
        if (keep.isNotEmpty()) parts.add("${keep.size} video" + if (useMusic) " (YouTube Music)" else "")
        if (res.queries.isNotEmpty()) parts.add("${res.queries.size} cụm đã tìm")
        if (res.subs.isNotEmpty()) parts.add("${res.subs.size} kênh đăng ký")
        val msg = if (parts.isEmpty()) {
            "Không thấy dữ liệu lịch sử trong file này. Hãy chọn file lịch sử xem (.json hoặc .html), subscriptions.csv hoặc cả file .zip Takeout."
        } else {
            "Đã nhập: " + parts.joinToString(" · ")
        }
        return Summary(msg, keep.size, q, s)
    }
}
