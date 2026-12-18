# SPLAYER cho Android TV

Ứng dụng nghe nhạc YouTube trên TV, điều khiển bằng điện thoại (quét mã QR) hoặc bằng remote TV.
Dựng từ nền kỹ thuật của app Savify Karaoke (NewPipe Extractor + ExoPlayer + server NanoHTTPD + QR).
Cách build/cài đặt giống hệt app karaoke: đưa toàn bộ thư mục lên GitHub → Actions → **Build APK** → tải `youtube-player.apk`.
**Lưu ý:** app không tự build khi đẩy code lên GitHub; vào Actions → Build APK → Run workflow để build.

## Giao diện TV (bố cục mới)
- **Thanh trên cùng**: logo + tên app + nhãn MUSIC TV; **khoảng trống giữa MUSIC TV và nút QR là dòng trạng thái** (“Kết quả cho …”, “Trang chủ · …”, hướng dẫn); bên phải: nút **QR** (có chấm tròn: xám = chờ điện thoại, xanh = đã kết nối; dòng “Chờ điện thoại kết nối / Remote Đã Kết Nối” nằm trong hộp thoại QR) (mở hộp mã QR kết nối remote), nút **Cài đặt**, nút **Sáng/Tối** (mặt trời/mặt trăng, ngay bên phải nút Cài đặt; bấm để đổi giao diện sáng ↔ tối, được nhớ lại), Wi-Fi, đồng hồ. **Bấm vào logo** (góc trái) từ Yêu thích / danh sách phát để quay về trang tìm kiếm cũ.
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

## Đăng ký kênh (không cần đăng nhập)
- Giữ **OK** (hoặc MENU) trên một bài → **🔔 Đăng ký kênh** (hoặc **🔕 Huỷ đăng ký kênh**). Đăng ký lưu ngay trong app, không cần tài khoản YouTube.
- Bấm nút ❤ Yêu thích → tab **📺 Đăng ký**: gồm kênh đăng ký trong app và kênh nhập từ Google Takeout (một danh sách chung, không trùng tên; hiện tối đa 400 kênh đầu). **OK** = xem toàn bộ video của kênh, **giữ OK** = huỷ đăng ký (có hộp xác nhận).
- Video mới của các kênh đăng ký hiện ở Trang chủ, mục **Bài mới từ kênh bạn đăng ký**.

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

## Trang chủ, gợi ý khi gõ, nhập lịch sử YouTube (không cần đăng nhập)
App không đăng nhập tài khoản YouTube nên không đọc được lịch sử xem của tài khoản. Thay vào đó app **tự nhớ trên TV** những gì bạn nghe.

### Trang chủ 🏠 (nút 🏠 trên thanh trên, hoặc bấm logo)
- Mở app là vào Trang chủ (nếu đã có lịch sử/yêu thích; lần đầu thì vào thể loại đầu tiên như cũ).
- Hàng chip: các cụm đã tìm gần đây 🕘 và kênh hay nghe 📺 (OK = tìm / xem video của kênh, BACK quay về Trang chủ).
- **Nghe gần đây**, **Nghe nhiều nhất** (từ 2 lần nghe), **Video yêu thích**.
- **Bài mới từ kênh bạn thích**: video mới của kênh yêu thích, kênh nghe nhiều và kênh đã đăng ký (nhập từ Takeout). Tải ngầm, lưu tạm 3 giờ; bỏ qua bài đã nghe.
- **Gợi ý cho bạn**: video liên quan tới vài bài bạn hay nghe.
- Nút cuối trang: *Nhập lịch sử YouTube*, *Làm mới*, *Xoá lịch sử nghe*.
- Một bài được ghi vào lịch sử khi bạn chọn bài đó và nghe được từ 20 giây (bài tự phát lúc hàng đợi trống không tính). Lịch sử lưu ở `files/play_history.json` của app.

### Gợi ý khi gõ
- Bấm OK vào ô tìm kiếm: nếu ô trống sẽ hiện ngay **các cụm đã tìm + bài nghe gần đây** để chọn, khỏi gõ.
- Gõ từ 2 chữ: hiện gợi ý trong máy (bài đã nghe, bài yêu thích, cụm đã tìm) và gợi ý của YouTube.
- **Gõ chữ cái đầu**: gõ `ltv` ra “Lạc Trôi – …” nếu bài đó đã nghe hoặc đã yêu thích (không cần gõ dấu).
- Dùng remote: gõ xong bấm **BACK** để đóng bàn phím rồi bấm **↓** để chọn gợi ý, **OK** để tìm (bài trong máy: OK = thêm vào hàng đợi).
- Cụm tìm trên điện thoại cũng được nhớ cho TV gợi ý.

### Nhập lịch sử YouTube cũ bằng Google Takeout (làm một lần)
1. Vào takeout.google.com → chọn **YouTube và YouTube Music** → *Tất cả dữ liệu YouTube đã chọn* chỉ giữ **lịch sử**, **đăng ký** (có thể bỏ video để file nhẹ) → định dạng lịch sử chọn **JSON** → tạo bản xuất, tải file `.zip`.
2. Cách dễ nhất: trên điện thoại mở remote → Menu ☰ → **Nhập lịch sử YouTube (Takeout)** → chọn file `.zip` (hoặc file lịch sử `.json` / `subscriptions.csv`). Có thể chọn nhiều file cùng lúc.
3. Hoặc trên TV: Trang chủ → **Nhập lịch sử YouTube** → chọn file từ USB (chỉ chạy nếu box có bộ chọn file của Android).
- App đọc theo nội dung nên tên file bị dịch sang tiếng Việt cũng không sao. Nếu có lịch sử YouTube Music thì chỉ lấy phần nhạc.
- Nhập lại cùng file không bị nhân đôi số lần nghe. Cụm đã tìm và kênh đăng ký trong Takeout cũng được nhập (dùng cho gợi ý khi gõ và mục “Bài mới”).

### Mix của tôi 🔀
- Nút tím **Mix của tôi** nằm ngay cạnh nút 🏠 Trang chủ trên thanh trên cùng (và còn một nút lớn ở đầu Trang chủ): bấm 1 lần là thay hàng đợi bằng khoảng 60 bài hay nghe (lịch sử nghe + yêu thích, bài nghe nhiều được ưu tiên) xáo ngẫu nhiên và phát ngay, không gõ gì. Chưa có lịch sử thì app báo.
- Ô tìm kiếm: khi remote chọn tới, sáng viền cả hộp viên thuốc (không còn khung chữ nhật bên trong).

## Chọn thay vì gõ (dùng remote TV)
- **Ca sĩ / kênh bạn hay nghe** (Trang chủ): hàng ô tròn có ảnh, lấy từ lịch sử nghe + kênh yêu thích. OK = mở tất cả video của kênh.
- **Bài giống bài này** 🎯: nút “🎯 Giống” ở khung ĐANG PHÁT, và mục trong menu giữ OK trên mỗi bài. Hiện danh sách bài liên quan để chọn tiếp, BACK để quay lại.
- **Ghim cụm đã tìm thành thể loại**: giữ OK trên một cụm trong gợi ý (ô tìm trống) → thành thể loại trong Danh Mục. Trên Trang chủ, giữ OK trên chip 🕘 → chọn *Ghim thành thể loại* hoặc *Thêm vào Tìm nhanh*.
- **Tìm nhanh** ⚡ (Trang chủ): Nhạc vàng, Bolero, Remix mới, Nhạc không lời, Thiền / ngủ. Giữ OK trên chip → *Xoá chip* hoặc *Khôi phục chip mặc định*.
- **Cụm hay dùng khi gõ**: dưới ô tìm kiếm (chỉ hiện lúc đang gõ) có hàng “+ nhạc, + remix, + karaoke, + lyrics, + beat, + mới nhất, + không lời, + playlist”: bấm là điền thêm vào ô tìm, không cần gõ.


## Cập nhật: hàng nút tròn, tắt màn hình, thanh lọc, Radio ít bài, Tìm lại, giờ giấc
- **Hàng nút tròn nằm ngay dưới ô tìm kiếm và luôn hiển thị ở mọi trang**: 🏠 Trang chủ · 🔀 Mix của tôi · ❤ Yêu thích · 📁 Nhạc trong máy · ⬇ Tải sẵn · ⏻ **Tắt màn hình**. Nút micro vẫn ở đầu hộp tìm kiếm. Từ kết quả bấm **LÊN** sẽ dừng ở thanh lọc (nếu có) rồi tới hàng nút này, rồi tới ô tìm kiếm.
- **Tắt màn hình (⏻)**: hiện màn hình đen tuyệt đối che toàn bộ giao diện để giả như tắt tivi; TV vẫn mở, nhạc vẫn phát. **Bấm phím bất kỳ trên remote TV** (hoặc chạm màn hình) là hiện lại giao diện. Phím play/pause/next trên remote vẫn điều khiển nhạc mà không làm hiện màn hình; lệnh từ điện thoại (thêm bài, âm lượng…) cũng không làm hiện lại; thông báo nhỏ tạm ẩn khi đang đen.
- **Thanh lọc** (trên lưới kết quả, chỉ hiện khi xem kết quả tìm kiếm thường): các chip 🔎 là **gợi ý thật của YouTube** cho đúng cụm đang tìm (vd tìm “bolero” ra “bolero trữ tình”, “bolero hải ngoại”). OK trên chip là tìm lại bằng cụm đó và focus nhảy tới bài đầu tiên; không có mạng thì dùng 4 từ cố định (live, lyrics, remix, hay nhất). Chip đỏ **🎤 Cùng ca sĩ · tên kênh** mở tất cả video của kênh/ca sĩ của bài đang chọn trong kết quả (chưa chọn bài thì lấy bài đầu tiên); BACK quay lại kết quả cũ.
- **Ít bài như này**: giữ OK (hoặc MENU) trên một bài → **🚫 Đừng gợi ý bài kiểu này** → chọn *Tránh cả kênh* hoặc *Chỉ tránh bài này*. **Bài giống bài này**, **Gợi ý cho bạn**, **Bài mới từ kênh bạn thích** và **Mix của tôi** sẽ tránh kênh/bài đó (kết quả tìm kiếm thường và Nghe gần đây không bị lọc). Bỏ chặn: Trang chủ → nút **🚫 Danh sách tránh** ở cuối trang → OK trên mục muốn bỏ chặn.
- **Tìm lại** (Trang chủ): hàng 5 chip gồm 3 cụm tìm gần nhất + cụm tìm nhiều nhất (từ 2 lần), thiếu thì bù bằng cụm gần đây. OK là tìm lại; giữ OK để ghim thành thể loại hoặc thêm vào Tìm nhanh. Hàng Tìm nhanh không còn các chip 🕘 như trước.
- **Nhớ giờ giấc theo thể loại**: mỗi lần tìm một cụm khớp chip **Tìm nhanh**, app đếm theo khung giờ (sáng 5–11h, chiều 11–17h, tối 17–22h, khuya 22–5h). Từ **2 lần** trở lên trong cùng khung giờ, chip đó được đẩy lên đầu hàng Tìm nhanh vào giờ đó (tối đa 3 chip, có dấu 🕒). Chưa đủ dữ liệu thì giữ thứ tự cũ.

## Cập nhật: Gợi ý cho bạn (hot YouTube + hay xem), Đăng ký kênh, ẩn/hiện hàng chờ
- **Gợi ý cho bạn khi tìm kiếm**: bấm OK vào ô tìm kiếm khi ô còn trống → ngoài cụm đã tìm và bài nghe gần đây còn có mục **✨ Gợi ý cho bạn** gồm tối đa 4 dòng xen kẽ **🔥 video hot trên YouTube** (mục Thịnh hành của YouTube, nếu không lấy được thì dùng kết quả tìm “nhạc hot nhất hiện nay”) và **⭐ video bạn hay xem** (nghe nhiều nhất trong lịch sử trên TV). OK trên dòng = thêm vào hàng đợi. Video hot tải ngầm lần đầu (lưu tạm 3 giờ); chưa có mạng thì chỉ hiện video hay xem.
- **Gợi ý cho bạn ở Trang chủ**: nay gồm video hot YouTube + video hay xem + video liên quan, xen kẽ nhau; hiện cả khi chưa có lịch sử nghe. Nút *Làm mới* ở cuối trang tải lại cả video hot.
- **Đăng ký kênh**: xem mục “Đăng ký kênh” ở trên (thay cho “Kênh yêu thích”).
- **Nút ẩn/hiện hàng chờ** (biểu tượng danh sách + tam giác): nằm trong hàng nút tròn, **giữa nút Tải sẵn ⬇ và nút Tắt màn hình ⏻**. Bấm để ẩn cửa sổ HÀNG ĐỢI TIẾP THEO (nhạc vẫn phát, hàng đợi vẫn giữ nguyên) → lưới kết quả rộng ra và hiện **thêm 1 bài mỗi hàng** (vd đang 2 bài/hàng thì thành 3; tối đa 5). Bấm lần nữa để hiện lại hàng chờ. Khi đang ẩn biểu tượng có gạch chéo. Trạng thái không được nhớ: mở lại app hàng chờ luôn hiện.

## Cập nhật: bảng chủ đề khi tìm kiếm, trang chủ gọn, Gợi ý cho bạn không giới hạn
- **Bảng chủ đề khi bấm ô tìm kiếm**: ngay khi bàn phím hiện (ô còn trống), dưới ô nhập chữ xổ xuống **một hàng ngang** các nút: ✨ Gợi ý cho bạn · 🎵 Âm nhạc · 🎮 Game · 📰 Tin tức · ⚽ Thể thao · 🔴 Trực tiếp · 💄 Làm đẹp · 🎓 Học tập · 🎬 Phim · 😂 Hài · 🍳 Nấu ăn · ✈ Du lịch · 💻 Công nghệ · 👶 Thiếu nhi · 🚗 Xe cộ · 🎙 Podcast · 🌿 Thiên nhiên · 💪 Sức khỏe · 🐶 Thú cưng · 🧠 Khám phá. Bấm ↓ từ ô nhập để xuống hàng này, ←/→ để chọn, OK để xem ngay. **✨ Gợi ý cho bạn** mở trang riêng gồm video hot YouTube + video mới của kênh đăng ký/yêu thích + video bạn hay xem + video liên quan, cuộn xuống mãi không hết.
- **Nút ẩn/hiện hàng chờ**: sau khi bấm, con tro remote **đứng yên trên nút đó** (không nhảy xuống các bài hát), bấm tiếp để hiện lại ngay.
- **Trang chủ**: bấm 🏠 thì con trỏ nằm sẵn trên **🔀 Mix của tôi**. Đã bỏ mục *Video yêu thích* (đã có nút ❤ tròn) và hàng *Tìm lại* (các cụm như Nhạc trẻ … Trữ tình quê hương, đã có trong Danh Mục). Hàng **Tìm nhanh** chữ to hơn.
- **Gợi ý cho bạn (Trang chủ)** nay là danh sách **không giới hạn**: cuộn gần cuối là tự tải thêm (hết nguồn cá nhân thì tìm thêm theo cụm hay tìm và các thể loại phổ biến). Mục này nằm cuối trang chủ.
- **Mix của tôi hoạt động thế nào**: bấm 1 lần = **thay hàng đợi bằng khoảng 60 bài** lấy ngẫu nhiên từ lịch sử nghe + video yêu thích (bài nghe nhiều có cơ hội cao hơn, không lặp) rồi **phát ngay từ bài đầu**, hết bài này tự sang bài sau. Nếu chưa có lịch sử nghe/yêu thích thì báo “Chưa có bài hay nghe”.

## Cập nhật tiếp: bảng chủ đề hiện ngay khi chọn ô tìm kiếm, tải thêm không giới hạn, đầu trang cố định
- **Bảng chủ đề**: chỉ cần di chuyển remote tới ô tìm kiếm (chưa bấm OK, chưa có bàn phím) là hàng chip chủ đề hiện ngay để chọn (↓ xuống hàng chip).
- **Gợi ý cho bạn** (ở Trang chủ và ở trang chip ✨): cuối danh sách có nút **⬇ Tải thêm video**; cuộn gần cuối hoặc tới nút này là tự tải thêm, bấm OK để tải thêm bất cứ lúc nào.
- **Đầu trang cố định**: nút **🔀 Mix của tôi** và hàng **Tìm nhanh** nay nằm cố định phía trên lưới, cả ở Trang chủ lẫn trang kết quả tìm kiếm, nên bấm Tìm nhanh xong vẫn bấm ↑ lên lại được. (Ẩn khi xem Yêu thích, kênh, danh sách phát.)


## Cập nhật: Gợi ý cho bạn nhanh hơn & dùng chung một nguồn, nút ✨ Gợi ý cho bạn, sửa remote
- **Nút ✨ Gợi ý cho bạn** nằm ngay bên phải nút **🔀 Mix của tôi** (ở đầu Trang chủ/kết quả tìm và ở hàng nút tròn dưới ô tìm kiếm). Bấm: đang ở Trang chủ thì nhảy thẳng xuống phần gợi ý; ở nơi khác thì mở trang Gợi ý. Chip ✨ Gợi ý cho bạn trong bảng chủ đề khi tìm kiếm cũng đi cùng đường này.
- **Một nguồn gợi ý duy nhất** cho Trang chủ, trang ✨, bảng gợi ý khi bấm ô tìm kiếm và nút Gợi ý: video hot + bài hay xem + kênh đăng ký/yêu thích + bài liên quan, hết thì tìm thêm theo cụm hay tìm và thể loại phổ biến.
- **Tải nhanh hơn**: các nguồn mạng tải **song song** (4 luồng) thay vì lần lượt, nguồn nào chậm quá 14 giây thì bỏ qua; app **tải sẵn ngầm** vài chục video nên cuộn tới là có ngay, đổi trang qua lại không phải tải lại. Đã sửa chỗ khoá chung làm các lần tải kênh chặn mọi tìm kiếm khác. Ảnh thumbnail tải bằng 6 luồng và bỏ qua ảnh đã cuộn qua.
- **Thumbnail to hơn** trong phần Gợi ý: khi hàng chờ đang hiện, hiển thị 2 cột thẻ lớn như lúc tìm kiếm (không bao giờ thu thành danh sách nhỏ 1 cột); ẩn hàng chờ thì tối đa 3 cột.
- **Bảng chip + gợi ý khi vào ô tìm kiếm**: bảng nằm trong khung cuộn (cao tối đa ~60% màn hình). Vào ô tìm kiếm bấm **↓** là xuống hàng chip chủ đề, tiếp tục ↓ chọn các dòng gợi ý bên dưới (cụm đã tìm, bài nghe gần đây, ✨ Gợi ý, + cụm hay dùng); khung tự cuộn theo dòng đang chọn.
- **Sửa lỗi remote ở Trang chủ**: bấm một chip **Tìm nhanh** ra kết quả rồi remote không lên lại được Mix của tôi / Tìm nhanh (phải bấm nút Trang chủ). Nay bấm chip không còn bị cướp focus về ô tìm kiếm, và ↑/↓ đi theo thứ tự cố định: Mix / Gợi ý → chip Tìm nhanh → chip lọc gợi ý tìm kiếm → lưới kết quả. Chip đổi thứ tự sau khi dùng thì con trỏ vẫn ở đúng chip đó.

## Cập nhật: thanh tìm kiếm lên đầu trang, 2 hàng nút mới ở khung ĐANG PHÁT, Bài đã phát, gợi ý theo thói quen
- **Thanh tìm kiếm nằm trên cùng**, từ chữ SPLAYER đến ô mạng/WiFi: 🎤 micro · ô nhập + XOÁ + TÌM + Danh Mục · Karaoke. Đã bỏ nhãn **MUSIC TV**. Dòng **“Kết quả cho …”** (và các dòng trạng thái khác) nằm ngay **dưới thanh tìm kiếm**. Hàng nút ngay dưới (Trang chủ, Mix, Gợi ý, Yêu thích, Ẩn/hiện hàng chờ, Tắt màn hình) giữ nguyên.
- **Khung ĐANG PHÁT có thêm 2 hàng nút (to hơn) dưới thanh âm lượng:**
  - **Hàng 1**: 🏠 Trang chủ · ❤ Yêu thích · Ẩn/hiện hàng chờ · **nút số giây tự phóng lớn** · ⏻ Tắt màn hình · 🕘 **Bài đã phát**. Các nút trùng chức năng với hàng nút dưới thanh tìm kiếm (hai nơi luôn đồng bộ: icon ẩn/hiện hàng chờ, màu nút Yêu thích).
  - **Nút số giây**: nằm giữa nút Ẩn/hiện hàng chờ và Tắt màn hình, **hiện số giây thực tế ngay trong nút** (vd 5 / giây). Bấm để đổi 3 → 5 → 10 → 15 → 30 → 60 → TẮT rồi quay lại 3. Dùng chung với mục “Tự phóng lớn video sau” trong Cài đặt.
  - **Hàng 2 (dưới cùng)**: 📁 Nhạc trong máy · ⬇ Tải sẵn · QR kết nối · ⚙ Cài đặt · ◐ Giao diện sáng/tối. (5 nút này đã chuyển từ hàng nút dưới thanh tìm kiếm và thanh trên cùng xuống đây.)
- **Bài đã phát (🕘)**: lưu **mọi bài YouTube đã phát quá 5 giây**, kể cả bài tự phát khi hàng đợi trống; mỗi bài một dòng, bài vừa nghe nằm trên cùng, có số lần đã phát và “x phút/giờ/ngày trước”. Gõ để lọc theo tên bài/ca sĩ; **Phát ngay** hoặc **+ Hàng đợi**; **XOÁ NHẬT KÝ** để làm trống (không ảnh hưởng Yêu thích / Nghe gần đây). Lưu tối đa 1000 bài, ghi từ phiên bản này trở đi.
- **Gợi ý thông minh theo thói quen** khi bấm vào ô tìm kiếm (ô còn trống, bàn phím hiện): đầu bảng có mục **🧠 Theo thói quen của bạn · buổi sáng/chiều/tối/khuya** gồm
  - chip 🕒 thể loại bạn hay tìm vào đúng khung giờ này (từ 2 lần), chip 🎤 ca sĩ/kênh nghe nhiều nhất, chip 🔁 cụm bạn tìm từ 2 lần trở lên;
  - dòng 🕒 bài bạn hay nghe vào khung giờ này (từ 2 lần);
  - dòng 🎯 **Giống bài đang phát**.
  Chưa có thói quen nào thì mục này không hiện. Khi đang gõ, các cụm tìm trùng điểm khớp được xếp theo số lần bạn đã tìm.


---
## PROFILE (HỒ SƠ) VÀ ĐỒNG BỘ GIỮA TV SAMSUNG + ANDROID

Chi tiết từng bước cho người lớn tuổi: xem file **HUONG_DAN_SUPABASE_NGUOI_LON_TUOI.html** (mở bằng trình duyệt, in ra giấy được).

- Nút **Profile** nằm ngay bên phải biểu tượng wifi. Chưa có profile: bấm để tạo (tên + mật khẩu + chọn 1 trong 10 biểu tượng). Đã có: xổ xuống danh sách để chọn, dưới cùng có nút **＋ Tạo profile mới**, **Đăng nhập hồ sơ khác**, **Mã khôi phục & đồng bộ**, **Sửa / xoá**.
- Mỗi profile có riêng: Yêu thích, Kênh đăng ký, Danh sách phát, Lịch sử nghe, Đã phát, gợi ý tìm kiếm, thể loại, chip Tìm nhanh, mục chặn gợi ý và mã khôi phục. Cài đặt chung của TV (giao diện, chất lượng, mạng) không đổi theo profile.
- Profile đầu tiên nhận luôn dữ liệu đang có trên TV (không mất gì). Đổi profile trên cùng TV không hỏi mật khẩu.
- **Tuỳ chỉnh mã**: trong Profile > Mã khôi phục & đồng bộ > ✏ Tuỳ chỉnh mã, đổi mã tự tạo thành mã dễ nhớ (6–20 chữ/số, không dấu, không được trùng). Đổi thật trên máy chủ: dữ liệu + hồ sơ chuyển sang mã mới, TV nào còn dùng mã cũ tự chuyển theo; app TV (Tizen) và app Android dùng chung 1 file `supabase_sync.sql` nên đổi ở máy nào cũng khớp.
- **Tự động đồng bộ**: mặc định mỗi 1 phút (đổi ở Cài đặt > "Tự đồng bộ mỗi": 30 giây / 1 / 2 / 5 / 10 / 30 phút). Sửa dữ liệu trên TV thì vẫn tự đẩy lên sau vài giây.
- TV mới: **Đăng nhập** bằng tên + mật khẩu, hoặc **Nhập mã khôi phục** (tự vào hồ sơ, không cần tên + mật khẩu). Tên profile không được trùng với ai khác; mật khẩu chỉ để tránh trùng hồ sơ nên không cần phức tạp.
- Cài đặt Supabase: chạy file `supabase_sync.sql` (1 file dùng chung cho cả app TV và app Android; chạy lại trên bản cũ của app nào cũng an toàn, tự nâng cấp dữ liệu đổi mã cũ), điền URL + ANON KEY: Tizen ở `js/syncconfig.js`, Android ở `SyncConfig.kt` (cả hai app phải điền giống nhau).
- Đồng bộ tự chạy khi mở app, sau mỗi thay đổi (vài giây) và 3 phút/lần. Chưa đồng bộ: cài đặt chung của TV, hàng đợi đang phát.
- Đổi profile trên TV Samsung sẽ nạp lại app (nhạc đang phát sẽ dừng); trên Android TV nhạc vẫn tiếp tục.

## Chế độ KARAOKE (bản mới)
- **Màn hình chào**: vào KARAOKE là hiện hình nền + lời mời quét mã trong **3 giây**, rồi nhạc tự phát (nếu điện thoại thêm bài sớm hơn thì phát ngay). Nhạc của 2 chế độ MUSIC,KARAOKE và YOUTUBE **tạm dừng hẳn** khi chuyển sang KARAOKE.
- **Thông báo đỏ hướng dẫn kết nối**: khi bài đã phát mà chưa từng có điện thoại nào kết nối trong lần mở app này, hiện hộp đỏ (nền trong suốt 50%) giữa màn hình, lệch lên trên để lời bài hát vẫn rõ. Có điện thoại kết nối một lần là ẩn luôn.
- **Yêu thích + lịch sử "HAY HÁT" riêng của KARAOKE**: lưu trên TV theo **tài khoản (hồ sơ)** đang dùng, **độc lập** với Yêu thích / Nghe gần đây của 2 chế độ kia, và **đồng bộ online** theo mã đồng bộ của tài khoản (nhóm `kfavs` + danh sách `kh` trong dữ liệu đồng bộ). Trên remote điện thoại có thêm tab **🎤 HAY HÁT** (bài hát nhiều lần nằm trên cùng, menu ⋮ → Xoá khỏi lịch sử, nút Xoá lịch sử hát). Yêu thích cũ đang lưu trên điện thoại tự được chuyển lên TV ở lần mở đầu. Chỉ bài do người dùng chọn mới được tính vào lịch sử (bài gợi ý tự phát không tính).
- **Thumbnail bài kế tiếp** (cả 3 chế độ): khi còn ≤ 20 giây hết bài và có bài kế tiếp, ngoài dòng chữ "Tiếp theo" ở đầu màn hình còn hiện ô thumbnail nhỏ + tên bài ở **góc phải bên dưới**, giống YouTube.
- **Bài tự phát (ngẫu nhiên)**: khi hàng đợi hết, nếu tài khoản đã có lịch sử hát thì chỉ phát lại bài trong lịch sử (bài hát nhiều lần có xác suất cao hơn, tránh lặp bài vừa phát); chưa có lịch sử mới dùng danh sách gợi ý mặc định.
- **Thông báo cập nhật**: bấm "BỎ QUA" chỉ có tác dụng trong lần mở app đó; mở app lần sau vẫn thông báo bản mới.
- **Thumbnail bài kế tiếp** nổi (nền đen trong suốt, bo góc, hiện mượt từ phải) trên hình bài đang phát. Riêng KARAOKE: khi hàng đợi trống, app chọn sẵn bài tự phát kế tiếp (từ lịch sử hát hoặc gợi ý) nên vẫn hiện thumbnail và tên bài; bài đó chính là bài sẽ phát.

## Remote điện thoại (MUSIC,KARAOKE / YOUTUBE / KARAOKE)
- **Kết quả tìm kiếm** (và tab Yêu thích, HAY HÁT): thẻ có **viền đầy đủ** màu xanh thép, bo góc, nền navy; phía sau là nền gradient tím-xanh đậm như bản web karaoke. Phần **đang phát** (thanh tua phía dưới và thẻ "đang phát" ở tab Hàng đợi) có **khung video** giống khung xem trước của bản web karaoke: viền ngoài xanh thép bo góc, bên trong là khung navy dày bo góc bao quanh hình video.
- **Thanh chip gợi ý theo thể loại** (Tất cả, Đã hát, Tone Nam, Tone Nữ, Song Ca, Bolero, Remix, … EDM): **chỉ hiện ở remote chế độ KARAOKE**; remote MUSIC,KARAOKE và YOUTUBE (và màn hình TV của 2 chế độ này) không có thanh này. Muốn thêm/bớt chip, sửa mảng `CHIPS` trong `assets/skaraoke/web/app.js`.
- **Nâng / hạ tone** bài đang phát: hàng nút `− TONE` / `TONE 0` (bấm giữa để về gốc) / `TONE +`, mỗi bước 1 nửa cung, từ −6 đến +6, tốc độ giữ nguyên. Tone tự về 0 khi sang bài mới. Chỉ dùng được khi TV phát bằng ExoPlayer; nếu bài đang chạy bằng trình phát dự phòng (iframe) thì nút bị khoá.

## Cập nhật: Danh Mục & chip karaoke trên TV (chế độ MUSIC,KARAOKE)
- **Bảng Danh Mục**: đi xuống rồi vẫn bấm ↑ lên được; ở mục trên cùng (Karaoke) bấm ↑ thêm một lần để đóng bảng và trả con trỏ về nút Danh Mục.
- **Bảng chip karaoke**: khi nút Karaoke **BẬT** và trỏ vào ô tìm kiếm, bảng gợi ý hiện hàng chip: Tất Cả, Đã Hát, Tone Nam, Tone Nữ, Song Ca, Bolero, Remix, Nhạc Trẻ, Tiền Chiến, Dân Ca, Thánh Ca, Mùa Xuân, Nhạc Vàng, Trữ Tình, Quê Hương, Nhạc Trịnh, Nhạc Đỏ, Cải Lương, Nhạc Hoa, Thiếu Nhi, Giáng Sinh, Beat Chuẩn (sửa mảng `KARAOKE_CHIPS` trong `MainActivity.kt`). **Đã Hát** mở nhật ký bài đã phát. Nút Karaoke **TẮT** thì quay về bảng chip chủ đề mặc định.

## Cập nhật: thương hiệu SPLAYER
- **Chỉ icon ngoài màn hình chính Android là YouTube nền đỏ** (`mipmap-*`). Mọi chỗ khác dùng logo/tên/wallpaper SPLAYER: header TV, banner TV (wallpaper), hộp thoại Thoát và Cập nhật (logo), icon + nền trang remote.
- Wallpaper (`res/drawable-nodpi/sk_wallpaper.jpg`) hiện ở: màn khởi động (~1.8s), nền chờ / chuyển bài trong khung video MUSIC,KARAOKE, nền chờ + 3 giây đầu mỗi bài ở KARAOKE, nền mờ toàn giao diện TV (lớp phủ ~88%, chỉnh ở `wallDrawable(...)` trong `buildUi`), nền mờ trang remote (`assets/*/wallpaper.jpg`, lớp phủ 90% trong `styles.css`).

## Hướng Dẫn Sử Dụng trong app
- Đầu bảng **Cài đặt** (cả MUSIC,KARAOKE · YOUTUBE và KARAOKE) có nút xanh lá **📖 Hướng Dẫn Sử Dụng**: 3 tab theo 3 chế độ, mỗi tab giải thích từng nút trên giao diện + trong Cài đặt + remote điện thoại và có 1 kịch bản dùng đủ tính năng. Dùng ←/→ để đổi tab, ↓ để cuộn nội dung, nút ĐÓNG ở cuối.
- Nội dung nằm ở mảng `SECTIONS` trong `app/src/main/java/vn/savify/karaoke/UserGuide.kt` (sửa chữ ở đó khi thêm/đổi nút).

## Chế độ 4: STIVI (xem truyền hình trực tuyến)
- Menu **Chế độ** (nút tím ở thanh trên) có thêm mục **📺 STIVI**: mở màn hình riêng chạy giao diện STivi (133 kênh) trong WebView. Code: `StiviActivity.kt`, giao diện: `app/src/main/assets/stivi/`.
- Phím remote: Lên/Xuống hoặc CH+/CH- đổi kênh · Trái mở danh sách kênh · OK ngắn hiện thông tin · **giữ OK** hoặc MENU/Xanh dương mở menu (chế độ, chất lượng, tỷ lệ hình, hẹn giờ…) · Đỏ yêu thích · Xanh lá đổi nhóm · Vàng kênh trước · Back 2 lần để thoát về app.
- Trong menu của STivi chọn MUSIC, KARAOKE hoặc YOUTUBE sẽ quay về app ở chế độ đó. Vào STIVI thì nhạc đang phát tạm dừng.
- Danh sách kênh: dùng bản nhúng `assets/stivi/data/channels.json`, tự thử tải mới từ link trong `data/config.json` (cần mạng). Trên Android không có AVPlay của Samsung nên phát bằng thẻ `<video>`; khả năng phát HLS tuỳ WebView của từng box.

## Cập nhật: chế độ STUBE, Sắp xếp kênh trong STivi
- Chế độ **YOUTUBE** đổi tên thành **STUBE** (menu Chế độ, thông báo, Hướng Dẫn Sử Dụng).
- **STivi** đã sửa lỗi giao diện bị phóng lớn (chỉ thấy 1 phần màn hình): trang giờ tự co vừa khít 1920×1080.
- **STivi → danh sách kênh bên trái**: cạnh nút **⇄ ĐỔI CHẾ ĐỘ** có thêm nút **⇅ SẮP XẾP KÊNH** (bấm Trái để lên hàng nút, Phải để sang nút này, OK để mở).
  - Trong popup: Lên/Xuống chọn kênh → **OK** để cầm kênh → **Lên/Xuống** dời chỗ (CH+/CH− dời 10 kênh, gõ số để dời thẳng tới vị trí đó) → **OK** để thả.
  - Bấm Lên ở dòng đầu để tới hàng nút: **LƯU** (áp dụng, danh sách bên trái sắp theo thứ tự mới và số kênh đánh lại từ 1), **MẶC ĐỊNH** (về thứ tự gốc, rồi bấm LƯU), **HỦY**. Phím Xanh lá = LƯU nhanh.
  - Thứ tự được nhớ trên TV, kể cả khi tải lại danh sách kênh; kênh mới thêm sau này tự xếp xuống cuối.
- **STivi – menu Chế độ** nay chia 2 cột (2 nút trên cùng nằm giữa phía trên), dùng Lên/Xuống/Trái/Phải để di chuyển; không còn bị mất phần dưới.
- **STivi – lúc chờ kênh tải**: hiện wallpaper của app thay cho nút play tròn đen mặc định của WebView.
- **STivi – kênh lỗi (15/12, đợt 2)**: 21 kênh lỗi (SCTV1/3/12/14/16/18, TH Vĩnh Long 5, Tây Ninh, Thừa Thiên Huế, Quảng Ngãi, Bắc Ninh, Cao Bằng, Hải Phòng 1/3, Hưng Yên, Ninh Bình, Nghệ An, Phú Thọ, Sơn La) được đổi link dự phòng mới và đưa lên đầu danh sách (nhóm "Cần kiểm tra"). Kênh nào phát được thì tự rời khỏi nhóm này ở lần mở sau.
- **Thông báo lỗi** mọi kênh không phát được đều là "Không phát được luồng này".
- **Có tiếng không hình** (Tây Ninh): nếu link chỉ có tiếng quá 3,5 giây thì tự chuyển sang link dự phòng kế tiếp.
- **STivi (15/12 tối)**: tất cả kênh đã phát được nên danh sách về thứ tự nhóm ban đầu (VTV đầu tiên, VTV1 = số 1). Thứ tự tự sắp xếp trước đó được xóa 1 lần; từ giờ sắp xếp mới sẽ được nhớ như bình thường.

## Cập nhật: báo mất mạng to rõ, tự nhận lại mạng, F5 nhanh, icon xúc xắc mới
- **Báo mất mạng (mọi chế độ: Nhạc, STUBE, STIVI, Karaoke)**: khi TV mất mạng quá ~2,5 giây, đầu màn hình hiện **thanh ĐỎ chữ lớn** nói rõ bị gì:
  - *MẤT KẾT NỐI WI-FI* (hoặc *MẠNG LAN* nếu dùng dây): TV không còn nối mạng nào (router tắt / mất điện / rút dây).
  - *CÓ WI-FI NHƯNG KHÔNG RA ĐƯỢC INTERNET*: vẫn nối Wi-Fi nhưng modem/cáp quang đứt Internet.
  - Có đồng hồ đếm "Đã mất mạng: …" và hướng dẫn tải lại.
- **Tự nhận lại mạng**: khi mạng về (cùng Wi-Fi hoặc đã chuyển sang Wi-Fi khác) hiện **thanh XANH "ĐÃ CÓ MẠNG LẠI"** và app tự tải lại sau ~1,5 giây (Nhạc/STUBE/Karaoke: phát lại bài đang kẹt, nạp lại trang đang xem, cập nhật IP/QR; STIVI: tải lại trang nếu mất mạng từ 10 giây trở lên, ngắn hơn thì để kênh tự phát lại).
- **F5 nhanh (mọi chế độ)**:
  - Phím **F5** hoặc phím **REFRESH** (bàn phím / remote có phím này) – luôn dùng được, kể cả khi có mạng (để cứu app bị đứng hình).
  - Khi thanh đỏ đang hiện: **GIỮ nút OK khoảng 1 giây** trên remote.
  - Hoặc bấm nút **↻ TẢI LẠI NGAY (F5)** trên thanh đỏ (chuột / màn cảm ứng).
- **Icon xúc xắc mới**: vẽ bằng code (khối vuông bo góc, 5 chấm khoét rỗng, to và rõ), thay cho emoji 🎲 bị hiện thành 4 chấm khó nhìn trên TV. Dùng ở ô tìm kiếm, hàng nút dưới khung ĐANG PHÁT và vòng nút nhanh (CH+/CH−).
- **Đệm cả bài phòng mất mạng**: bài đang phát được tải trước toàn bộ phần chưa phát (tối đa 30 phút / 80MB bộ nhớ đệm), nên mất mạng giữa chừng app vẫn hát hết bài. Còn khoảng 20 giây cuối bài mà vẫn mất mạng thì hiện thông báo "SẮP HẾT BÀI — đang mất mạng nên bài kế tiếp chưa phát được"; khi có mạng lại app tự phát bài tiếp bình thường. (Bài nhạc trong máy / đã tải về không bị ảnh hưởng.)
- **Bảng hỏi thoát to, nền đỏ (mọi chế độ)**: bấm Back để thoát ở Nhạc/STUBE ("THOÁT SPLAYER?"), Karaoke ("THOÁT KARAOKE?") và STIVI ("THOÁT STIVI?") đều hiện bảng **nền đỏ phủ kín màn hình**, chữ trắng rất lớn, 2 nút to **Ở LẠI** (chọn sẵn, tránh bấm nhầm) và **THOÁT**. Trái/Phải để chọn, OK để xác nhận, Back = ở lại. STIVI trước đây chỉ hiện dòng chữ nhỏ "Bấm Back lần nữa".
- **Hộp thoát chung 6 nút cho cả 4 chế độ (MUSIC, STUBE, KARAOKE, STIVI)**: bấm Back đến bước thoát thì luôn hiện cùng một hộp, nền đỏ phủ kín màn hình, chữ rất lớn:
  - hàng 1: **Ở LẠI** (chọn sẵn) | **LÀM MỚI (F5)**
  - hàng 2: **3 chế độ còn lại** (đang ở chế độ nào thì chế độ đó bị ẩn đi) – bấm để chuyển ngay
  - hàng 3: **THOÁT APP** (đóng hẳn app, tắt cả nhạc/karaoke đang chạy)
  - Back khi hộp đang hiện = ở lại. STIVI trên app Android dùng cùng hộp này (bản Tizen vẫn dùng bảng HTML cũ).
