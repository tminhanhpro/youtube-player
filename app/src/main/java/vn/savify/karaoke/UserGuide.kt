package vn.savify.karaoke

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Hộp thoại "Hướng Dẫn Sử Dụng": 3 tab theo 3 chế độ (MUSIC,KARAOKE · YOUTUBE · KARAOKE).
 * Mỗi tab giải thích ngắn gọn từng nút trên giao diện + trong Cài đặt, kèm 1 kịch bản dùng đủ tính năng.
 * Dùng chung cho cả 2 màn hình (vn.savify.karaoke và vn.savify.skaraoke). Sửa nội dung ở mảng SECTIONS.
 */
object UserGuide {
    private const val GREEN = 0xFF2E9E4F.toInt()
    private const val GREEN_DARK = 0xFF1F7A3A.toInt()
    private const val GREEN_TXT = 0xFF7CE08F.toInt()
    private const val CARD = 0xFF101A33.toInt()
    private const val BORDER = 0xFF3C4A7A.toInt()

    class Block(val title: String, val body: String)
    class Section(val tab: String, val blocks: List<Block>)

    val SECTIONS: List<Section> = listOf(
        // ------------------------------------------------------------------ MUSIC,KARAOKE
        Section(
            "MUSIC · KARAOKE", listOf(
                Block(
                    "Đây là chế độ gì?",
                    "Nghe nhạc YouTube trên TV, điều khiển bằng remote TV hoặc điện thoại (quét mã QR). Bật nút Karaoke là biến thành máy hát karaoke.\n" +
                        "• Đổi chế độ: bấm nút Chế độ (màu tím) rồi chọn MUSIC · KARAOKE / YOUTUBE / KARAOKE."
                ),
                Block(
                    "Thanh tìm kiếm (trên cùng)",
                    "• Micro: nói để tìm bài.\n" +
                        "• Ô tìm: di remote tới ô, bấm OK thêm một lần để hiện bàn phím. Gõ xong bấm Tìm/Enter hoặc BACK.\n" +
                        "• XOÁ: xoá hết chữ trong ô. TÌM: tìm ngay.\n" +
                        "• Danh Mục ▾: danh sách thể loại để tìm nhanh. Giữ OK (hoặc nút Xoá) để xoá thể loại, có nút tạo thể loại mới. Bấm ↑ ở mục trên cùng để đóng bảng.\n" +
                        "• Karaoke: BẬT (sáng đỏ) thì mọi lần tìm tự thêm chữ \"karaoke\". Khi trỏ vào ô tìm sẽ hiện bảng chip thể loại hát (Tone Nam, Tone Nữ, Song Ca, Bolero, Remix, Nhạc Trẻ…). TẮT thì về chip chủ đề mặc định. Bật/tắt ở TV hay điện thoại đều đồng bộ.\n" +
                        "• Profile (cạnh biểu tượng wifi): mỗi người một hồ sơ riêng gồm Yêu thích, Đã phát, thể loại… đồng bộ online."
                ),
                Block(
                    "Hàng nút tròn dưới ô tìm",
                    "• 🏠 Trang chủ: nghe gần đây, nghe nhiều, bài mới từ kênh yêu thích, gợi ý.\n" +
                        "• 🔀 Mix của tôi: thay hàng đợi bằng khoảng 60 bài hay nghe, xáo ngẫu nhiên và phát ngay.\n" +
                        "• ✨ Gợi ý cho bạn: video hot và bài hay xem.\n" +
                        "• ❤ Yêu thích: 3 tab Danh Sách Phát · Video · Kênh, có Backup / Khôi phục.\n" +
                        "• Ẩn/hiện hàng chờ: ẩn cột hàng đợi để lưới kết quả rộng hơn (nhạc vẫn phát).\n" +
                        "• ⏻ Tắt màn hình: che đen giả như tắt TV, nhạc vẫn phát; bấm phím bất kỳ để hiện lại."
                ),
                Block(
                    "Lưới kết quả (bên trái)",
                    "• OK trên bài: thêm vào cuối hàng đợi (đang phát bài gợi ý thì phát ngay).\n" +
                        "• Giữ OK (hoặc MENU) trên bài: menu Yêu thích, Tải nhạc, Phát ngay, Thêm vào hàng đợi, Xem video kênh, Đăng ký kênh, Đừng gợi ý bài kiểu này, Bài giống bài này.\n" +
                        "• Nút ⬇ ở góc ảnh: tải bài về máy.\n" +
                        "• Playlist (nhãn DANH SÁCH PHÁT): OK để mở, giữ OK để thêm tối đa 100 bài vào hàng đợi.\n" +
                        "• Chip 🔎 phía trên: gợi ý tìm sát hơn. Chip đỏ 🎤 Cùng ca sĩ: mở mọi video của kênh."
                ),
                Block(
                    "Hàng đợi (ở giữa)",
                    "Mỗi bài có 5 nút: Phát ngay · ❤ Yêu thích · Lên · Xuống · Xoá.\n" +
                        "Chân khung: tổng thời gian, nút Lưu (lưu cả hàng đợi thành một danh sách phát trong Yêu thích) và Dán Link (thêm bài từ link hoặc mã YouTube, hoặc cả playlist)."
                ),
                Block(
                    "Khung ĐANG PHÁT (bên phải)",
                    "• Màn hình nhỏ: nút ⛶ phóng to toàn màn hình. Bấm INFO / Vàng / CH+ để phóng to ngay, bấm phím bất kỳ để thu nhỏ.\n" +
                        "• Thanh tiến trình: chọn bằng remote, ←/→ tua 10 giây, giữ để tua nhanh dần.\n" +
                        "• Nút điều khiển: lùi 10s · phát/tạm dừng · bài kế · tiến 10s · ❤ yêu thích bài này · phát lại từ đầu · phát ngẫu nhiên (bật: bài kế là 1 bài bất kỳ trong hàng đợi; cũng có trên vòng tròn CH+/CH−) · lặp lại (tắt → 1 bài → cả hàng đợi) · 🎯 Giống (bài liên quan).\n" +
                        "• Thanh âm lượng: chính là âm lượng hệ thống của TV, đồng bộ với phím VOL.\n" +
                        "• Hàng nút 1: 🏠 · ❤ · ẩn/hiện hàng chờ · số giây tự phóng lớn (bấm để đổi 3/5/10/15/30/60/TẮT) · ⏻ · 🕘 Bài đã phát (nhật ký, lọc, phát lại, xoá nhật ký).\n" +
                        "• Hàng nút 2: 📁 Nhạc trong máy (phát file mp3, mp4… hoặc thư mục) · ⬇ Tải sẵn (tải Yêu thích / hàng đợi về máy để phát không cần mạng) · QR (hiện mã kết nối điện thoại) · ⚙ Cài đặt · ◐ giao diện Sáng/Tối."
                ),
                Block(
                    "Remote điện thoại (quét mã QR)",
                    "• Ba tab: TÌM KIẾM · DANH SÁCH (hàng đợi: Lên, Xuống, Xoá, Phát ngay) · ♥ YÊU THÍCH.\n" +
                        "• Nút YT cạnh ô tìm: chọn nguồn tìm kiếm.\n" +
                        "• Thanh điều khiển dưới cùng: Hát lại · Phát/Tạm dừng · Qua bài · âm lượng, thanh tua −10s/+10s.\n" +
                        "• Hàng − TONE / TONE 0 / TONE +: hạ/nâng tone mỗi bước nửa cung (−6…+6), tốc độ giữ nguyên; bấm giữa để về tone gốc; sang bài mới tone tự về 0.\n" +
                        "• Thả tim, vỗ tay, tin nhắn chạy chữ lên màn hình TV.\n" +
                        "• ☰ Cài đặt: ngôn ngữ, tên điện thoại, chế độ karaoke, âm lượng, chất lượng video, sáng/tối, tự phóng lớn, chữ đậm tương phản cao, quản lý thể loại, nhập lịch sử YouTube (Takeout), đặt lại ghép nối."
                ),
                Block(
                    "Cài đặt trên TV (nút ⚙)",
                    "• Trình phát: AUTO / EXOPLAYER / IFRAME. Chọn AUTO; đổi thì bài đang phát tải lại và phát tiếp.\n" +
                        "• Độ phân giải tối đa: 360 / 480 / 720 / 1080p.\n" +
                        "• Tự phát gợi ý khi hết hàng đợi: BẬT thì hết bài app tự phát bài gợi ý.\n" +
                        "• Số bài mỗi hàng kết quả: 1 → 2 → 3 → 4.\n" +
                        "• Tự phóng lớn video sau: số giây không bấm remote thì video tự phóng to (hoặc TẮT).\n" +
                        "• Tự đồng bộ mỗi: chu kỳ đồng bộ hồ sơ online (30 giây … 30 phút).\n" +
                        "• Phụ đề (CC): BẬT/TẮT.\n" +
                        "• Kiểm tra cập nhật: tìm bản mới trên GitHub và cài.\n" +
                        "• Hiển thị 2 cột: bảng Cài đặt xếp 2 cột.\n" +
                        "• Khôi phục 5 thể loại mặc định · Đặt lại ghép nối (ngắt mọi điện thoại, đổi mã QR) · XONG."
                ),
                Block(
                    "🎬 Kịch bản dùng đủ tính năng",
                    "1. Mở app, bấm QR rồi quét bằng điện thoại để kết nối.\n" +
                        "2. Bấm Karaoke (sáng đỏ), trỏ vào ô tìm, chọn chip \"Song Ca\" → chọn vài bài, OK để thêm vào hàng đợi.\n" +
                        "3. Trên điện thoại: tìm thêm bài, hạ/nâng TONE cho hợp giọng, thả tim, gửi tin nhắn \"Tới lượt bạn hát!\".\n" +
                        "4. Trong hàng đợi: Lên/Xuống để sắp thứ tự; thích bài nào thì bấm ❤; bấm Lưu để giữ cả buổi hát thành danh sách.\n" +
                        "5. Tắt Karaoke, bấm 🔀 Mix của tôi để nghe nhạc thường; mở 🕘 Bài đã phát để phát lại bài đã nghe.\n" +
                        "6. Đi ngủ: bấm ⏻ Tắt màn hình cho đỡ chói, nhạc vẫn phát."
                )
            )
        ),
        // ------------------------------------------------------------------ YOUTUBE
        Section(
            "YOUTUBE", listOf(
                Block(
                    "Đây là chế độ gì?",
                    "Giao diện xem YouTube kiểu chuyên xem video: trang chủ, thịnh hành, các chủ đề, kênh đăng ký… Chọn video để xem ngay trên TV. Bấm nút Chế độ (tím) để chuyển qua lại; nhạc đang phát ở chế độ MUSIC được nhớ và phát tiếp khi quay lại."
                ),
                Block(
                    "Thanh tìm kiếm và thanh danh mục",
                    "• Ô tìm, micro, TÌM, XOÁ: giống chế độ MUSIC (OK vào ô để hiện bàn phím).\n" +
                        "• Hàng tab: Trang chủ · Thịnh hành · Dành cho bạn · Yêu thích · Âm nhạc · Hoạt hình · Trò chơi · Tin tức · Công nghệ · Trực tiếp · Đăng ký · Thư viện · Cài đặt. Các tab chủ đề (Thịnh hành, Âm nhạc, Trò chơi…) hiện video theo chủ đề.\n" +
                        "• Đăng ký: video mới của các kênh đã đăng ký. Yêu thích: video / kênh đã thích. Thư viện: video đã xem gần đây.\n" +
                        "• Cài đặt: mở bảng cài đặt (giống mục Cài đặt bên dưới).\n" +
                        "• Kết quả YouTube tìm kiếm cũng có viền bo góc như chế độ MUSIC; cuộn tới cuối là tự tải thêm."
                ),
                Block(
                    "Khi bấm vào một video",
                    "• OK: mở trang xem video (video phát bên trên, danh sách VIDEO LIÊN QUAN bên dưới để chọn tiếp).\n" +
                        "• Giữ OK (hoặc MENU) trên video: menu Yêu thích, Đăng ký kênh, Xem video kênh này…\n" +
                        "• Bấm BACK để quay về danh sách trước đó. Bấm INFO / Vàng / CH+ để phóng to, phím bất kỳ để thu nhỏ.\n" +
                        "• Dải chữ \"Bài tiếp theo\" hiện ở đầu màn hình khi còn khoảng 20 giây hết video."
                ),
                Block(
                    "Remote điện thoại ở chế độ này",
                    "Dùng chung remote với chế độ MUSIC: tìm video, thêm vào danh sách, điều khiển phát/dừng/qua bài/âm lượng/tua, nâng hạ TONE (khi TV phát bằng ExoPlayer). Chế độ này không có thanh chip thể loại karaoke."
                ),
                Block(
                    "Cài đặt",
                    "Cùng bảng Cài đặt như chế độ MUSIC: Trình phát, Độ phân giải tối đa, Tự phát gợi ý, Số bài mỗi hàng, Tự phóng lớn, Tự đồng bộ, Phụ đề (CC), Kiểm tra cập nhật, Hiển thị 2 cột, Khôi phục thể loại, Đặt lại ghép nối. Với YouTube nên đặt Độ phân giải 1080p và Phụ đề tuỳ thích."
                ),
                Block(
                    "🎬 Kịch bản dùng đủ tính năng",
                    "1. Bấm nút Chế độ → YOUTUBE.\n" +
                        "2. Mở tab Thịnh hành, chọn một video để xem; trong trang xem, chọn tiếp từ VIDEO LIÊN QUAN.\n" +
                        "3. Giữ OK trên video → Yêu thích; giữ OK → Đăng ký kênh; chọn \"Xem video kênh này\" để xem cả kênh.\n" +
                        "4. Bấm tab Đăng ký xem video mới của các kênh đã đăng ký; tab Yêu thích xem lại video đã thích; tab Thư viện xem lại video vừa xem.\n" +
                        "5. Dùng điện thoại tìm \"nhạc thư giãn\" hoặc đổi âm lượng, tua video từ điện thoại.\n" +
                        "6. Quay lại chế độ MUSIC bằng nút Chế độ; bài đang nghe trước đó sẽ phát tiếp."
                )
            )
        ),
        // ------------------------------------------------------------------ KARAOKE (S-Karaoke)
        Section(
            "KARAOKE", listOf(
                Block(
                    "Đây là chế độ gì?",
                    "Máy hát karaoke chuyên dụng: TV chỉ hiện video lời bài hát, mọi thao tác chọn bài làm trên điện thoại (quét mã QR). Khi vào, TV hiện hình nền SPLAYER và lời mời quét mã khoảng 3 giây rồi nhạc tự phát. Nhạc của hai chế độ kia tạm dừng."
                ),
                Block(
                    "Nút trên TV (remote TV)",
                    "• OK: hiện bảng mã QR lớn để quét kết nối. Trên bảng có 3 nút: Cài đặt · Đặt lại ghép nối (ngắt mọi điện thoại, đổi mã QR) · Đóng. BACK cũng đóng bảng.\n" +
                        "• Play/Pause, Next trên remote TV: tạm dừng / qua bài.\n" +
                        "• BACK: hiện thông báo đỏ \"THOÁT KARAOKE?\", chọn Ở LẠI hoặc THOÁT.\n" +
                        "• Đầu mỗi bài hiện wallpaper 3 giây; còn khoảng 20 giây hết bài hiện ô \"Tiếp theo\" (thumbnail + tên bài) ở góc phải dưới.\n" +
                        "• Hết hàng đợi thì tự phát bài từ lịch sử hát của bạn (bài hát nhiều có xác suất cao hơn)."
                ),
                Block(
                    "Remote điện thoại (chế độ này)",
                    "• 4 tab: TÌM KIẾM · DANH SÁCH (hàng đợi) · ♥ YÊU THÍCH · 🎤 HAY HÁT (lịch sử hát, bài hát nhiều nằm trên; ⋮ → Xoá khỏi lịch sử; nút Xoá lịch sử hát).\n" +
                        "• Thanh chip thể loại (chỉ có ở chế độ này): Tất cả, Đã hát, Tone Nam, Tone Nữ, Song Ca, Bolero, Remix, Nhạc Trẻ, Tiền Chiến, Dân Ca… Beat Chuẩn. Bấm chip để lọc bài hát.\n" +
                        "• Ô tích \"Chế độ karaoke\" trong ☰ Cài đặt: bật thì mọi lần tìm tự thêm chữ karaoke.\n" +
                        "• Thanh điều khiển dưới cùng: Hát lại · Phát/Tạm dừng · Qua bài · âm lượng · tua −10s/+10s.\n" +
                        "• Hàng − TONE / TONE 0 / TONE +: nâng hạ tone nửa cung (−6…+6), tốc độ giữ nguyên; bấm giữa về tone gốc; bài mới tự về 0.\n" +
                        "• Khung ĐANG PHÁT có viền khung video; bấm ♡ để thêm Yêu thích; nút tin nhắn / thả tim hiển thị lên màn hình TV.\n" +
                        "• ☰ Cài đặt: ngôn ngữ, tên điện thoại, âm lượng, chất lượng video, sáng/tối, chữ đậm tương phản cao."
                ),
                Block(
                    "Cài đặt trên TV (nút Cài đặt trên bảng QR)",
                    "• Trình phát: AUTO / EXOPLAYER / IFRAME (dự phòng khi video không phát được).\n" +
                        "• Độ phân giải tối đa: 360 → 480 → 720 → 1080p.\n" +
                        "• Dòng chữ Tiếp theo: ALWAYS (luôn hiện) / LAST_30S (30 giây cuối) / OFF.\n" +
                        "• Tự phát bài gợi ý: ON/OFF khi hết hàng đợi.\n" +
                        "• Ngôn ngữ trên TV: vi / en.\n" +
                        "• Xong: đóng bảng."
                ),
                Block(
                    "🎬 Kịch bản dùng đủ tính năng",
                    "1. Chọn chế độ KARAOKE; bấm OK trên remote TV để hiện mã QR rồi quét bằng điện thoại.\n" +
                        "2. Tab TÌM KIẾM: bấm chip \"Tone Nữ\" hoặc \"Song Ca\", chọn bài, bấm Thêm vào danh sách.\n" +
                        "3. Khi bài lên, bấm − TONE / TONE + cho vừa giọng; bấm TONE 0 để trở về tone gốc.\n" +
                        "4. Tab DANH SÁCH: sắp lại thứ tự; ♡ lưu bài hay vào YÊU THÍCH.\n" +
                        "5. Thả tim, vỗ tay hoặc gửi tin nhắn lên TV để cổ vũ.\n" +
                        "6. Tab 🎤 HAY HÁT: mở lại các bài đã hát nhiều, bấm chip \"Đã hát\" để lọc nhanh.\n" +
                        "7. Hát xong bấm BACK trên remote TV → THOÁT."
                )
            )
        )
    )

    private fun bodyText(act: Activity, t: String, q: (Int) -> Int) = TextView(act).also {
        it.text = t; it.setTextColor(0xFFE8ECF8.toInt())
        it.setTextSize(TypedValue.COMPLEX_UNIT_PX, q(23).toFloat())
        it.setLineSpacing(q(4).toFloat(), 1f)
    }

    /** Icon thật đang dùng ngoài giao diện (IconView vẽ bằng code, hoặc emoji giống nút trên màn hình) đứng trước mục hướng dẫn. */
    private fun iconFor(act: Activity, line: String, q: (Int) -> Int): Pair<View, String> {
        fun iv(kind: String, color: Int = Color.WHITE): View = IconView(act, kind, color)
        fun em(e: String): View = TextView(act).also {
            it.text = e; it.gravity = Gravity.CENTER; it.setTextColor(Color.WHITE)
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, q(26).toFloat())
        }
        // 1) dòng bắt đầu bằng emoji/ký hiệu: dùng đúng icon của nút đó, bỏ ký hiệu khỏi chữ
        val first = line.codePointAt(0)
        if (first > 0x2000 && !Character.isLetterOrDigit(first)) {
            val n = Character.charCount(first)
            val sym = line.substring(0, n)
            val rest = line.substring(n).trimStart()
            val v: View = when (sym) {
                "❤", "♥", "♡" -> iv("heart", 0xFFC2185B.toInt())
                "⏻" -> iv("power", 0xFF455A64.toInt())
                "⚙" -> iv("gear", 0xFFEF6C00.toInt())
                "⬇" -> iv("download")
                "⛶" -> iv("fullscreen")
                "🎤" -> iv("mic")
                "📁" -> iv("folder")
                "🔎" -> iv("search", 0xFFC62828.toInt())
                else -> em(sym)
            }
            return v to rest
        }
        // 2) dòng bắt đầu bằng tên nút: gán icon theo nút tương ứng ngoài giao diện
        val rules = listOf(
            "Micro" to ("mic" to Color.WHITE),
            "Ô tìm" to ("search" to 0xFFC62828.toInt()),
            "XOÁ" to ("close" to Color.WHITE),
            "Danh Mục" to ("chevron" to Color.WHITE),
            "Karaoke:" to ("karaoke" to 0xFFE53935.toInt()),
            "Ẩn/hiện" to ("queue" to 0xFF3949AB.toInt()),
            "Nút ⬇" to ("download" to Color.WHITE),
            "Màn hình nhỏ" to ("fullscreen" to Color.WHITE),
            "Nút điều khiển" to ("play" to Color.WHITE),
            "Thanh điều khiển" to ("play" to Color.WHITE),
            "Hàng − TONE" to ("note" to Color.WHITE),
            "Thả tim" to ("heart" to 0xFFC2185B.toInt()),
            "Yêu thích:" to ("heart" to 0xFFC2185B.toInt()),
            "Cài đặt:" to ("gear" to 0xFFEF6C00.toInt()),
            "Kiểm tra cập nhật" to ("download" to Color.WHITE),
            "Đặt lại ghép nối" to ("replay" to Color.WHITE),
            "Khôi phục" to ("replay" to Color.WHITE),
            "OK: hiện bảng mã QR" to ("qr" to Color.WHITE),
            "Play/Pause" to ("play" to Color.WHITE),
            "BACK" to ("close" to Color.WHITE),
            "Xong" to ("check" to Color.WHITE),
            "Profile" to ("wifi" to Color.WHITE),
            "Nút YT" to ("search" to 0xFFC62828.toInt()),
            "Đổi chế độ" to ("swap" to 0xFF8E24AA.toInt())
        )
        for ((k, v) in rules) if (line.startsWith(k)) return iv(v.first, v.second) to line
        return iv("dot", 0xFF7CE08F.toInt()) to line
    }

    /** Mở hộp thoại; startTab = 0 (MUSIC,KARAOKE) / 1 (YOUTUBE) / 2 (KARAOKE). */
    fun show(act: Activity, startTab: Int = 0, onClose: (() -> Unit)? = null) {
        val sc = (act.resources.displayMetrics.widthPixels / 1920f).coerceIn(0.4f, 2.5f)
        fun q(v: Int) = (v * sc).toInt()
        fun rr(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = Color.WHITE) = GradientDrawable().also {
            it.setColor(color); it.cornerRadius = q(r).toFloat(); if (stroke > 0) it.setStroke(q(stroke), strokeColor)
        }
        fun tv(t: String, size: Int, color: Int, bold: Boolean = false) = TextView(act).also {
            it.text = t; it.setTextColor(color)
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, q(size).toFloat())
            if (bold) it.typeface = Typeface.DEFAULT_BOLD
        }

        val d = Dialog(act)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card = LinearLayout(act)
        card.orientation = LinearLayout.VERTICAL
        card.background = rr(CARD, 28, 3, GREEN)
        card.setPadding(q(36), q(26), q(36), q(26))

        val title = tv("📖  HƯỚNG DẪN SỬ DỤNG", 38, GREEN_TXT, true)
        card.addView(title, LinearLayout.LayoutParams(-1, -2))

        val tabs = LinearLayout(act)
        tabs.orientation = LinearLayout.HORIZONTAL
        val scroll = ScrollView(act)
        val content = LinearLayout(act)
        content.orientation = LinearLayout.VERTICAL
        scroll.addView(content, android.widget.FrameLayout.LayoutParams(-1, -2))
        scroll.isFocusable = true
        scroll.isVerticalScrollBarEnabled = true
        scroll.setOnFocusChangeListener { v, f -> v.background = if (f) rr(0x14FFFFFF, 14, 3, 0xFFFFEB3B.toInt()) else null }
        scroll.setPadding(q(14), q(10), q(14), q(10))

        val tabViews = ArrayList<TextView>()
        var cur = -1
        fun select(i: Int) {
            cur = i
            tabViews.forEachIndexed { k, t ->
                val on = k == i
                t.setTextColor(if (on) Color.WHITE else 0xFFC8D0E8.toInt())
                t.background = rr(if (on) GREEN else 0xFF1E2A4A.toInt(), 18, 2, if (on) Color.WHITE else BORDER)
            }
            content.removeAllViews()
            for (b in SECTIONS[i].blocks) {
                val scenario = b.title.startsWith("🎬")
                content.addView(tv(b.title, 28, if (scenario) 0xFFFFD54F.toInt() else GREEN_TXT, true),
                    LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(16) })
                val holder = LinearLayout(act)
                holder.orientation = LinearLayout.VERTICAL
                if (scenario) {
                    holder.background = rr(0x2234C759, 14, 2, GREEN)
                    holder.setPadding(q(16), q(12), q(16), q(12))
                }
                for (line in b.body.split("\n")) {
                    val bullet = line.startsWith("• ")
                    val txt = if (bullet) line.substring(2) else line
                    val row = LinearLayout(act)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.TOP
                    if (bullet) {
                        val (view, rest) = iconFor(act, txt, ::q)
                        row.addView(view, LinearLayout.LayoutParams(q(44), q(36)).also { it.rightMargin = q(10); it.topMargin = q(2) })
                        row.addView(bodyText(act, rest, ::q), LinearLayout.LayoutParams(0, -2, 1f))
                    } else {
                        row.addView(bodyText(act, txt, ::q), LinearLayout.LayoutParams(0, -2, 1f))
                    }
                    holder.addView(row, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(4) })
                }
                content.addView(holder, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(6) })
            }
            scroll.scrollTo(0, 0)
        }
        SECTIONS.forEachIndexed { i, s ->
            val t = tv(s.tab, 26, Color.WHITE, true)
            t.gravity = Gravity.CENTER
            t.isFocusable = true
            t.isClickable = true
            t.setPadding(q(22), 0, q(22), 0)
            t.setOnClickListener { select(i) }
            t.setOnFocusChangeListener { v, f ->
                if (f) { select(i); (v as TextView).background = rr(GREEN, 18, 6, 0xFFFFEB3B.toInt()) }
            }
            tabViews.add(t)
            tabs.addView(t, LinearLayout.LayoutParams(0, q(64), 1f).also { it.rightMargin = if (i < SECTIONS.size - 1) q(12) else 0 })
        }
        card.addView(tabs, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = q(14) })
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).also { it.topMargin = q(10) })

        val close = tv("ĐÓNG", 30, Color.WHITE, true)
        close.gravity = Gravity.CENTER
        close.isFocusable = true
        close.isClickable = true
        close.background = rr(GREEN_DARK, 18, 3, Color.WHITE)
        close.setOnFocusChangeListener { v, f -> v.background = if (f) rr(GREEN, 18, 7, 0xFFFFEB3B.toInt()) else rr(GREEN_DARK, 18, 3, Color.WHITE) }
        close.setOnClickListener { d.dismiss() }
        card.addView(close, LinearLayout.LayoutParams(-1, q(72)).also { it.topMargin = q(12) })

        d.setContentView(card)
        d.setOnDismissListener { onClose?.invoke() }
        d.setCancelable(true)
        d.window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.setDimAmount(0.8f)
            w.setGravity(Gravity.CENTER)
            val dm = act.resources.displayMetrics
            w.setLayout((dm.widthPixels * 0.78f).toInt(), (dm.heightPixels * 0.9f).toInt())
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        d.show()
        val first = startTab.coerceIn(0, SECTIONS.size - 1)
        select(first)
        tabViews[first].post { tabViews[first].requestFocus() }
    }

    /** Nút "Hướng Dẫn Sử Dụng" màu xanh lá đặt đầu bảng Cài đặt. */
    fun button(act: Activity, widthPx: Int, heightPx: Int, textPx: Float, startTab: Int, onClick: () -> Unit): TextView {
        val b = TextView(act)
        b.text = "📖  Hướng Dẫn Sử Dụng"
        b.setTextColor(Color.WHITE)
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx)
        b.typeface = Typeface.DEFAULT_BOLD
        b.gravity = Gravity.CENTER
        b.isFocusable = true
        b.isClickable = true
        fun bg(color: Int, stroke: Int, sc: Int) = GradientDrawable().also {
            it.setColor(color); it.cornerRadius = heightPx * 0.3f; it.setStroke(stroke, sc)
        }
        val s2 = (heightPx * 0.05f).toInt().coerceAtLeast(2)
        b.background = bg(GREEN, s2, Color.WHITE)
        b.setOnFocusChangeListener { v, f ->
            v.background = if (f) bg(GREEN, s2 * 3, 0xFFFFEB3B.toInt()) else bg(GREEN, s2, Color.WHITE)
        }
        b.setOnClickListener { onClick() }
        return b
    }
}
