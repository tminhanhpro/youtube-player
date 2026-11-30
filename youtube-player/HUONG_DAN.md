# YOUTUBE PLAYER cho Android TV

Ứng dụng nghe nhạc YouTube trên TV, điều khiển bằng điện thoại (quét mã QR) hoặc bằng remote TV.
Dựng từ nền kỹ thuật của app Savify Karaoke (NewPipe Extractor + ExoPlayer + server NanoHTTPD + QR).
Cách build/cài đặt giống hệt app karaoke: đưa toàn bộ thư mục lên GitHub → Actions → **Build APK** → tải `youtube-player.apk`.
**Lưu ý:** app không tự build khi đẩy code lên GitHub; vào Actions → Build APK → Run workflow để build.

## Giao diện TV (bố cục mới)
- **Thanh trên cùng**: logo + tên app, trạng thái remote, 3 nút tròn **Yêu thích** (hồng), **Nhạc trong máy** (xanh lá), **Tải sẵn về máy** (xanh ngọc, hiện số bài đang tải); bên phải: nút **QR** (mở hộp mã QR kết nối remote), nút **Cài đặt**, nút **Sáng/Tối** (mặt trời/mặt trăng, ngay bên phải nút Cài đặt; bấm để đổi giao diện sáng ↔ tối, được nhớ lại), Wi-Fi, đồng hồ. **Bấm vào logo** (góc trái) từ Yêu thích / danh sách phát để quay về trang tìm kiếm cũ.
- **Hàng tìm kiếm**: micro, ô tìm + nút **XOÁ** (xoá hết chữ trong ô tìm, nằm bên trái nút TÌM) + nút **TÌM** + nút **Danh Mục ▾** (mở danh sách thể loại; giữ OK hoặc nút Xoá để xoá thể loại, có nút tạo thể loại mới), nút **Karaoke**.
- **Trái**: lưới kết quả (mặc định 2 bài/hàng; Cài đặt → "Số bài mỗi hàng kết quả" xoay vòng 1 → 2 → 3 → 4). Mỗi bài có nút tải xuống ở góc ảnh.
- **Giữa**: **HÀNG ĐỢI TIẾP THEO** — mỗi bài có 5 nút: Phát ngay, **Yêu thích** (❤ hồng = đã yêu thích, bấm lại để bỏ), Lên, Xuống, Xoá; chân khung có tổng thời gian và nút **Dán Link** (thêm bài từ link YouTube).
- **Phải**: **ĐANG PHÁT** — màn hình nhỏ (nhãn độ phân giải, nhãn ĐANG PHÁT/ĐANG TẠM DỪNG, nút phóng to), tiêu đề, kênh, thanh tiến trình, 6 nút (lùi 10s, phát/dừng, bài tiếp, tua 10s, **phát lại từ đầu**, **lặp lại**), thanh trượt âm lượng.

## Chức năng mới
- **Lặp lại** (nút cuối hàng điều khiển): bấm xoay vòng TẮT → lặp 1 bài → lặp cả hàng đợi.
- **Nhạc & video trong máy** (nút xanh lá): *Chọn & phát ngay…*, *+ Thêm file…*, *+ Thêm thư mục…* (chọn bằng bộ chọn file của Android; nếu TV không có bộ chọn sẽ báo "TV này chưa hỗ trợ"). Phát mp3, m4a, wav, flac, ogg, opus, aac, mp4, mkv, webm, mov, m4v. Có ô lọc, nút *Phát ngay* / *+ Hàng đợi* cho từng bài và *Thêm tất cả vào hàng đợi*. Thư mục đã thêm hiện thành thẻ, bấm ✕ để bỏ.
- **Tải sẵn về máy** (nút xanh ngọc): chọn *Kiểu tải* (Hình + tiếng / Chỉ tiếng m4a) và *Chất lượng* (360p / 720p / 1080p / Cao nhất; trên 720p app tải hình + tiếng riêng rồi tự ghép thành mp4, file nặng hơn, video không có đúng mức sẽ lấy mức gần nhất); *Phạm vi tải*: Yêu thích hoặc Hàng đợi hiện tại → *Tải về*; danh sách bài đã tải có lọc, *Phát ngay*, *+ Hàng đợi*, *Xoá*; mục *Tiến độ* có *Huỷ tất cả* và *Xoá dòng đã xong*. Bài đã tải phát thẳng từ file, không cần mạng. Cũng có thể bấm biểu tượng tải trên từng bài hoặc phím **Xanh dương** trên remote. File lưu trong `Android/data/vn.savify.youtubeplayer/files/Music/YoutubePlayer` (Android không cho đổi/mở thư mục này từ app). Chỉ dùng cho mục đích cá nhân, tôn trọng bản quyền.
- **Dán Link**: dán link YouTube (tự lấy từ clipboard nếu có) để thêm bài vào hàng đợi.
- Đã bỏ khỏi bản này: nút LED, hình ảnh chờ, điều khiển LED/thiết bị (theo ảnh mẫu).

## Phím remote TV
| Phím | Tác dụng |
|---|---|
| OK trên một bài | Phát ngay (nếu đang phát bài gợi ý) hoặc thêm vào cuối hàng đợi |
| MENU hoặc **giữ OK** trên một bài | Mở menu: Thêm/Xoá Yêu thích, Tải nhạc, Phát ngay, Thêm vào hàng đợi, **Xem video kênh này** (tự tải toàn bộ video của kênh, cuộn tới cuối tự tải tiếp; BACK để quay lại kết quả trước) |
| OK trên bài ở hàng đợi | Phát ngay bài đó |
| OK trên nút của bài ở hàng đợi | Phát / Lên / Xuống / Xoá; MENU = xoá khỏi hàng đợi |
| Giữ OK trên thể loại tự tạo | Xoá thể loại |
| Nút ⛶ ở góc màn hình phát | Phóng to toàn màn hình |
| **INFO (ⓘ)**, hoặc nút **Vàng**, hoặc **CH+** | Phóng to video đang phát ngay lập tức (bấm lại để thu nhỏ) |
| **Bất kỳ phím nào** khi đang toàn màn hình | Thu nhỏ ngay lập tức |

## Mã QR, danh mục, lưới kết quả
- Nút **Ẩn/Hiện** nằm bên phải ô "CỔNG": ẩn thì mã QR biến mất hoàn toàn, danh mục âm nhạc trồi lên để thấy nhiều thể loại hơn (trạng thái được nhớ).
- Mọi thể loại (cả 5 thể loại mặc định) có nút **Xoá** ngay trên dòng; có thể khôi phục thể loại mặc định trong Cài đặt; bấm sẽ hiện hộp xác nhận giữa màn hình (mặc định chọn "GIỮ LẠI").
- *Cài đặt → Số bài mỗi hàng kết quả*: xoay vòng 3 → 2 → 1. Chế độ 1 bài/hàng hiển thị dạng danh sách (ảnh bên trái, tên bên phải).

## Tự phóng to
Mặc định sau **5 giây không bấm phím nào trên remote TV**, màn hình phát tự phóng to toàn màn hình.
Đổi số giây trong *Cài đặt → Tự phóng lớn video sau*: xoay vòng 3 → 5 → 10 → 15 → 30 → 60 giây → TẮT (không tự phóng lớn).
Lệnh từ điện thoại (thêm bài, âm lượng, thả tim, tin nhắn…) **không** làm thu nhỏ.

## Tìm kiếm dùng chung TV ↔ điện thoại
- Tìm trên điện thoại → kết quả hiện luôn trên lưới của TV.
- Tìm trên TV (gõ/nói/chọn thể loại) → kết quả hiện luôn ở tab Tìm kiếm của remote điện thoại.
- Mặc định app là **tìm nghe nhạc** (không thêm chữ "karaoke"). Mỗi lần mở app, chế độ karaoke luôn **tắt**.

## Chế độ Karaoke (đồng bộ TV ↔ điện thoại)
- **TV**: nút **Karaoke** nằm cạnh ô tìm kiếm. Bật → nút sáng đỏ, mọi tìm kiếm trên TV (gõ, nói, chọn thể loại, tải thêm) tự thêm chữ *karaoke*; từ khoá đang hiện được tìm lại ngay.
- **Điện thoại**: ô tích **Chế độ karaoke** nằm trong menu ☰ và trong bảng nguồn/thể loại của remote.
- **Đồng bộ**: bật/tắt ở bên nào thì bên kia đổi theo (điện thoại cập nhật qua trạng thái TV mỗi giây; điện thoại đổi thì gọi `POST /api/karaoke {"on": true|false}`).

## Tìm kiếm giống YouTube
- Kết quả gồm **video (cả MV) và danh sách phát (playlist)**, thứ tự theo YouTube; cuộn/di chuyển tới cuối là **tự tải tiếp, không giới hạn** (cả trên TV lẫn remote điện thoại).
- Playlist có nhãn **DANH SÁCH PHÁT** và số video. **OK** trên playlist = mở xem các video bên trong (cũng cuộn tải thêm không giới hạn), **BACK** để quay lại kết quả trước. **Giữ OK** hoặc **MENU** trên playlist = thêm tối đa 100 video của playlist vào hàng đợi.
- Điện thoại: bấm một playlist để mở, nút **+** của playlist = thêm cả danh sách vào hàng đợi.

## Âm lượng
Âm lượng của app chính là âm lượng hệ thống của TV/box: phím VOL+/VOL− trên remote TV và nút +/− hoặc thanh trượt trên điện thoại luôn đồng bộ với nhau.

## Ghi chú kỹ thuật
- `applicationId` = `vn.savify.youtubeplayer` (cài song song được với app Savify Karaoke cũ).
- Danh sách bài tự phát khi hàng đợi trống: `app/src/main/assets/seed.json`.
- Thể loại tự tạo lưu trong SharedPreferences (`cats`).
- Khoá ký APK `karaoke.jks` (mật khẩu `karaoke123`) chỉ dùng cho cài nội bộ.

## Cập nhật điều khiển bằng remote
- **Vị trí đang chọn rất nổi bật**: viền vàng dày + nền sáng + nút phóng to nhẹ nổi lên (cả trong hộp thoại Cài đặt).
- **Từ kết quả bấm LÊN** → luôn dừng ở nút **Danh Mục** trước (rồi mới sang ô tìm kiếm, TÌM, XOÁ, micro, Karaoke bằng phím trái/phải).
- **Ô tìm kiếm**: remote đi tới chỉ *chọn* ô; bấm **OK thêm 1 lần** mới hiện bàn phím. Gõ xong bấm Tìm/Enter trên bàn phím (hoặc BACK) là thoát gõ, remote di chuyển bình thường.
- **Video dài phát hết mới chuyển bài**: nếu mạng cắt ngang hoặc báo hết sớm, app tự lấy lại link và phát tiếp đúng chỗ đang dở (chỉ bấm nút "Bài tiếp" mới chuyển bài).
- **Phụ đề (CC) tắt hẳn khi phát** (cả ExoPlayer lẫn IFRAME). Có mục riêng trong *Cài đặt → Phụ đề (CC): TẮT/BẬT* (mặc định TẮT), đổi có hiệu lực ngay.
- **Chất lượng phát mặc định 1080p** (đổi được trong Cài đặt: 360/480/720/1080).
- **Đổi Cài đặt có hiệu lực ngay**: đổi trình phát / độ phân giải → bài đang phát tự tải lại và phát tiếp từ vị trí hiện tại; bật/tắt tự phát gợi ý, số bài mỗi hàng, tự phóng lớn cũng áp dụng liền (không cần thoát app).

## Kênh yêu thích
- Giữ **OK** (hoặc MENU) trên một bài → **⭐ Thêm kênh vào Yêu thích** (hoặc **💔 Bỏ kênh khỏi Yêu thích**).
- Bấm nút ❤ Yêu thích: các kênh đã lưu hiện thành các nút 📺 ở đầu trang. **OK** = xem toàn bộ video của kênh, **giữ OK** = bỏ kênh.

## Báo bài tiếp theo
Còn khoảng 20 giây là hết bài (và có bài kế tiếp: đầu hàng đợi, hoặc bài gợi ý tự phát khi hàng đợi trống), đầu màn hình hiện dải chữ chạy “♪ Bài tiếp theo: tên bài · kênh”, tự ẩn khi sang bài mới (chữ cỡ lớn, chạy chậm). Hiện cả khi video đang phóng lớn.

## Thanh tua bằng remote
Thanh tiến trình ở khung ĐANG PHÁT giờ là thanh trượt chọn được bằng remote, giống thanh âm lượng: di chuyển tới thanh, bấm **Trái/Phải** để tua 10 giây; **giữ phím** thì tua nhanh dần (30 giây, rồi 60 giây mỗi bước). Cảm ứng cũng kéo được.

## Nút điều khiển khung ĐANG PHÁT
- Hàng trên: lùi 10 giây · phát/tạm dừng · bài kế · tiến 10 giây.
- Hàng dưới: **yêu thích bài đang phát** (❤ hồng = đã yêu thích, bấm lại để bỏ) · hát lại từ đầu · lặp lại (tắt → 1 bài → cả hàng đợi).

## Yêu thích: 3 tab (Danh Sách Phát · Video · Kênh)
- Bấm nút ❤ trên đầu để mở Yêu thích. Đầu trang có 3 nút tab: **Danh Sách Phát**, **Video**, **Kênh**.
- **Danh Sách Phát**: mỗi danh sách là 1 hàng. OK trên hàng = đưa cả danh sách sang hàng đợi (thay hàng đợi hiện tại) và **phát video đầu ngay**. Giữ OK (hoặc phím MENU) = menu: phát ngay / thêm vào cuối hàng đợi / xoá.
- **Video**: video lẻ yêu thích (như trước). **Kênh**: kênh yêu thích (OK = xem video của kênh, giữ OK = bỏ kênh).
- **Nút “Lưu”** (bên trái “Dán Link” ở khung hàng đợi): lưu nguyên hàng đợi hiện tại thành 1 hàng trong tab Danh Sách Phát, tên là ngày giờ lưu (vd `29/11/2026 · 14:35`). Xoá bớt bài rồi bấm Lưu lần nữa sẽ tạo thêm 1 danh sách mới với ngày giờ mới. Danh sách lưu gồm cả bài đang phát (đứng đầu) và các bài trong hàng đợi.
- **Xoá bất cứ thứ gì trong 3 tab** đều hiện hộp xác nhận lớn màu đỏ giữa màn hình (mặc định chọn “GIỮ LẠI”, phải chọn “XOÁ” mới xoá).
- **Yêu thích playlist từ kết quả tìm kiếm**: giữ OK (hoặc MENU) trên playlist → “Thêm danh sách phát vào Yêu thích”; playlist hiện ❤ nhỏ khi đã yêu thích và nằm trong tab Danh Sách Phát.
- **Tìm playlist bằng mã**: gõ vào ô tìm kiếm link playlist (`...?list=PLxxxx`) hoặc chỉ mã (`PLxxxx…`, `OLAK5uy_…`, `UU…`) để mở danh sách video của playlist. Nút **Dán Link** cũng nhận link/mã playlist và thêm cả danh sách vào hàng đợi (link có sẵn video `v=` thì vẫn thêm riêng video đó).

### Xác nhận (hộp lớn màu đỏ giữa màn hình)
- **Phát một danh sách đã lưu** sẽ thay hàng đợi hiện tại: nếu hàng đợi (gồm bài đang phát) chưa được lưu thành danh sách nào thì app hỏi lại; chọn “PHÁT & THAY” để tiếp tục hoặc “GIỮ LẠI” rồi bấm “Lưu” trước. Hàng đợi trống hoặc đã được lưu thì phát luôn, không hỏi.
- **Bỏ tim ở bất kỳ đâu** (nút ❤ ở khung đang phát, nút ❤ trong hàng đợi, menu video/kênh/playlist khi tìm kiếm) cũng hiện hộp xác nhận “BỎ YÊU THÍCH”. Thêm tim thì vẫn thêm ngay.

### Backup Center / Backup / Khôi phục Yêu thích
- Ở **dưới trang Yêu thích** có 3 nút: **🗂 Backup Center** (góc trái), **💾 Backup**, **♻ Khôi phục**, và một dòng cho biết số bản backup + bản gần nhất.
- **Backup** tạo **thêm 1 bản backup mới** (cả 3 tab: Danh Sách Phát, Video, Kênh), không ghi đè bản cũ. Tối đa 30 bản; nếu Yêu thích không đổi so với bản mới nhất thì app báo không cần backup thêm.
- **Backup Center** mở popup liệt kê các bản backup theo ngày giờ (mới nhất ở trên), mỗi bản 1 hàng với nút **♻ Khôi phục** và **🗑 Xoá**. Cả hai đều có hộp xác nhận lớn màu đỏ giữa màn hình.
- **Khôi phục** (nút ở dưới trang): nếu có nhiều bản thì mở Backup Center để chọn; nếu chỉ có **1 bản** thì hỏi xác nhận luôn, không mở Backup Center. Khôi phục đưa cả 3 tab về đúng như lúc backup.
- Bản backup được lưu thành từng file trong bộ nhớ riêng của app (`files/fav_backups`). Bản backup đơn của phiên bản trước tự động được chuyển sang Backup Center.
- **Cài đè bản mới (update)** giữ nguyên Yêu thích và toàn bộ các bản backup, vì app giữ cùng mã ứng dụng + khoá ký `karaoke.jks`.

#### Backup sống sót khi gỡ app
- Mỗi bản backup còn được **sao tự động ra thư mục `Tải xuống/YoutubePlayer-Backup`** (file `yt-fav-….json`). Thư mục này nằm ngoài bộ nhớ riêng của app nên **không bị xoá khi gỡ app**.
- Android 10 trở lên: ghi qua MediaStore, không cần cấp quyền ghi. Android 9 trở xuống: app sẽ xin **quyền lưu trữ** (hãy bấm Cho phép). Android 10–12 cũng xin quyền đọc để thấy lại file sau khi cài lại.
- **Sau khi cài lại app:** mở app → app tự nạp lại các bản backup tìm thấy trong thư mục trên → vào Yêu thích → **Backup Center** (hoặc nút Khôi phục) để khôi phục. Nếu app hỏi quyền lưu trữ thì bấm Cho phép.
- Xoá một bản trong Backup Center sẽ xoá luôn bản sao ngoài (để lần sau không tự nạp lại).
- Lưu ý: nếu muốn chắc chắn, có thể chép thư mục `Tải xuống/YoutubePlayer-Backup` ra USB/điện thoại. Việc thấy lại file sau khi cài lại phụ thuộc phiên bản Android của box (chưa kiểm tra được trên máy thật).
