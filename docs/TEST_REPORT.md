# Báo cáo kiểm thử

Môi trường: Ubuntu x86_64 trên cloud. Không có macOS, Xcode, iOS SDK, simulator, iPhone hay điện thoại Android. Android chỉ chạy được trong QEMU
giả lập toàn phần (`/dev/kvm` không tồn tại) nên rất chậm.
**Chưa test nào chạy game.** Phần 1 và 2 là port iOS, phần 3 là app Auto Play cho Android.

## 1. Port iOS: converter và loader

Bằng chứng cho mọi dòng: output của `./run_tests.sh <apk>`, chạy lại từ thư mục build trống, kết thúc `ALL PASS`.

| ID | Function | Environment | Expected | Actual | Status | Evidence | Root cause | Fix | Retest |
|---|---|---|---|---|---|---|---|---|---|
| CNV-01 | Layout Mach-O | LIEF 1.0.0 | arm64, iOS, minos 16.0, hợp lệ | `(True, '')`, `[16, 0, 0]` | PASS | bước `layout` | – | – | – |
| CNV-02 | Relocation | Linux, ASan/UBSan | Khớp giá trị tính độc lập bằng pyelftools | 86.051 khớp, 0 lệch | PASS | `mismatch=0` | – | – | – |
| CNV-03 | Từ chối ghi ngoài vùng RW | như trên | rc = -4 | -4 | PASS | `out_of_range_rc=-4` | – | – | – |
| CNV-04 | Từng lệnh `x18` | Unicorn 2.1.4 | Trạng thái CPU/RAM như lệnh gốc | 15.206 lượt, 0 lệch | PASS | `A_runs` | 423 lỗi (A+B) lần đầu: Capstone khai báo sai toán hạng của `cmp` | Sửa phân loại đọc/ghi | PASS |
| CNV-05 | Cả hàm, `x18` bị phá trước mỗi lệnh | Unicorn 2.1.4 | Cùng đường đi, cùng ghi bộ nhớ | 600 hàm, 1.797 lượt, 1,37 triệu lệnh, 0 lệch | PASS | `B_runs` | (1) harness đọc canary khác địa chỉ; (2) SP đổi khi `x18` còn sống; (3) sai delta với `LSL #12` | Sửa harness; dời ô `x18` ảo; đọc delta từ encoding | PASS |
| CNV-06 | Vá hết `x18` và canary | Phân tích tĩnh | Không còn chỗ mở | Còn 21 mẫu `x18`, 77 chỗ canary cần xem tay | FAIL | `build/report.json` | `ldaxr/stlxr`, `br x18`, dữ liệu lẫn trong code | Chưa sửa | Chưa |

Giới hạn của CNV-05: lời gọi hàm con bị bỏ qua, mỗi lượt tối đa 1.500 lệnh, không đo độ phủ nhánh; 3 lượt bị loại vì dữ liệu ngẫu nhiên
làm chính code gốc đọc rác dưới SP; 6 hàm chứa lệnh chưa hỗ trợ không được chạy.

## 2. Port iOS: chức năng game

Danh sách lấy từ asset và chuỗi trong APK. Environment: iPhone iOS 16.7.x. Expected: giống bản Android. Actual, Evidence, Fix, Retest: không có, vì
chưa có bản chạy. Root cause chung: chưa có IPA.

| ID | Function | Status |
|---|---|---|
| FUN-01 | Khởi động, intro video + phụ đề, splash, loading, màn tải DLC | BLOCKED |
| FUN-02 | Menu, bản đồ khu vực, tutorial | BLOCKED |
| FUN-03 | Gameplay chạy, vuốt/chạm/nghiêng, va chạm, power-up, Fever mode | BLOCKED |
| FUN-04 | Mission, objective, reward, claw machine, blind box | BLOCKED |
| FUN-05 | Chọn nhân vật/trang phục, animation, inventory, shop, nâng cấp | BLOCKED |
| FUN-06 | Multiplayer/đua, bạn bè, leaderboard | BLOCKED |
| FUN-07 | Sự kiện (Maya, Rocket…), boss, minigame (BMX, kite, jetski, flappy…) | BLOCKED |
| FUN-08 | Pause/resume, game over, restart, settings, đa ngôn ngữ, âm thanh | BLOCKED |
| FUN-09 | Save/load, chuyển save bằng mã, đồng bộ | BLOCKED |
| FUN-10 | Mua hàng (Google Play Billing), video thưởng, Facebook, push | BLOCKED |
| FUN-11 | Background/foreground, mở lại sau force close | BLOCKED |
| GFX-01 | Texture, shader, ánh sáng, particle, camera, màn hình đen/trắng | BLOCKED |
| GFX-02 | Tỉ lệ khung hình, safe area, Retina, tọa độ chạm, FPS, so sánh với Android | BLOCKED |
| PERF-01 | Cold/warm start, CPU, GPU, RAM, leak, chơi 30 phút | BLOCKED |
| CRASH-01 | Crash khi chuyển màn, tải tài nguyên, mất server | BLOCKED |

Network và tài nguyên: xem [NETWORK_TEST_REPORT.md](NETWORK_TEST_REPORT.md) và [RESOURCE_DOWNLOAD_REPORT.md](RESOURCE_DOWNLOAD_REPORT.md).

## 3. Auto Play trên Android

Bản cuối: `autoplay.apk` 0.1, SHA-256 `04655f58454b05148d3c1892ef2fca9736414d3e38adcf0a43baee05d161eab6`. Số liệu gốc: [evidence/autoplay.txt](evidence/autoplay.txt).
A9 = Android 9 (Android-x86), A13 = Android 13 (Bliss OS), đều trong QEMU. “Đường thử” là đường chạy tự vẽ (`autoplay-android/standin`), **không phải game**:
nó kiểm tra đường đi của hình và cú vuốt, không chứng minh app chơi được game thật.
Dòng ghi “bản trước” đã đạt ở bản build cũ hơn trong cùng ngày và không chạy lại với bản cuối.

| ID | Function | Environment | Expected | Actual | Status | Evidence | Root cause | Fix | Retest |
|---|---|---|---|---|---|---|---|---|---|
| AP-01 | Lõi nhận diện và quyết định | JDK 21, Linux | Mọi unit test đạt | 19 class, 139 test đạt | PASS | mục 2 | – | – | – |
| AP-02 | Nhìn clip thật dài 1,5 giây | 26 hình khác nhau của clip | Không trượt vì chớp sáng hay mũi tên; làn có cột không bị coi là trống | Đúng cả hai | PASS | `ClipTest`, mục 2 | Lần đầu FAIL: tin vật chỉ thấy 2 lần; lấy vệt chói làm màu sàn | Cần 3 lần thấy; sàn phải khớp màu đã biết | PASS |
| AP-03 | Né hết vật cản, simulator khép kín | 100 đường, 30 hình/giây | Không đụng | Qua 97,1% của 1.851 hàng, đụng 53 lần | FAIL | mục 3 | Thường gặp nhất: hai vật cao liền nhau cần chuyển hai làn liên tiếp | Chưa | Chưa |
| AP-04 | Cài từ app Files | A13 | Cài được, đúng file | Cài được, SHA-256 khớp | PASS | mục 1 | – | – | – |
| AP-05 | Mở khóa “Chế độ cài đặt bị hạn chế” | A13 | Bật được dịch vụ theo hướng dẫn trong app | deny → ignore → allow, dịch vụ bật | PASS | mục 6 | Lần đầu không thấy menu ⋮: trang mở bằng intent không có menu này | Ghi đường đi đúng vào app và hướng dẫn | PASS |
| AP-06 | Ghi màn hình, foreground service, nút nổi, dừng | A9, A13 | Bật và tắt sạch, không crash | Đúng, 0 crash | PASS | mục 5 | – | – | – |
| AP-07 | Căn đường bằng tay | A13 | Vạch khớp, app dùng ngay | Khớp gần và xa | PASS | `autoplay-android/can-duong.jpg` | Lần đầu tốc độ học bằng vạch cũ bị giữ lại, đụng 29 thay vì 12 lần trong 8 giây đầu (mục 7) | Căn mới thì bỏ số đo cũ | PASS |
| AP-08 | Cú vuốt tới được ứng dụng phía trước | A9, A13, đường thử | Nhận đủ | 122/122 | PASS | mục 4, 5 | – | – | – |
| AP-09 | Né hết vật cản trên đường thử | A9 (8–10 hình/giây), A13 (7–8) | Không đụng | A9: 5/33, 7/35, 5/32 hàng (tắt Auto: 25/35). A13: 8/34, 3/34, 6/34 | FAIL | mục 4, 5 | Máy ảo cho quá ít hình mỗi giây, cộng với AP-03 | Không sửa được trong máy ảo | Chưa |
| AP-10 | Lưu nhật ký zip | A13 | Zip hợp lệ, phân tích lại được trên PC | 329 dòng, 324 hình, `Replay` đọc được | PASS | `tools/Replay.java` | – | – | – |
| AP-11 | Cập nhật đè bản cũ | A9 | Giữ quyền và số đã căn | Giữ đủ | PASS | adb | – | – | – |
| AP-12 | App bị crash giữa chừng | A9, A13, bản trước | Ngừng vuốt, dịch vụ tự lên lại | Đúng | PASS | adb | – | – | – |
| AP-13 | Đổi kích thước màn hình dọc/ngang | A9, A13, bản trước, bằng `wm size` | Không crash, chạy tiếp | Đúng | PASS | adb | – | – | – |
| AP-14 | Tắt màn hình, khởi động lại máy | A9, bản trước | Không crash, dịch vụ còn | Đúng | PASS | adb | – | – | – |
| AP-15 | Tự dò điểm tụ | A9, A13 | Tìm được | Báo “Không dò được” | FAIL | `Replay`: `ready=false` | Cần các cặp hình cách nhau khoảng 0,1 giây, máy ảo quá chậm | Chưa; căn bằng tay | Chưa |
| AP-16 | **Chơi trên game thật** | Điện thoại Android | Né được vật cản | – | NOT TESTED | – | Không có thiết bị ARM64; game cần tải nội dung từ server không truy cập được từ đây | – | – |
| AP-17 | Android 14 trở lên | – | Như A13 | – | NOT TESTED | – | Không có image dùng được | – | – |
| AP-18 | Play Protect cho cài | Điện thoại có Google Play | Cài được hoặc báo rõ | – | NOT TESTED | – | Máy ảo không có mạng, dịch vụ Google bị tắt cho nhẹ máy | – | – |
| AP-19 | Xoay máy thật, tắt màn hình trên Android 13+, pin, nhiệt, FPS của game khi bật app | Điện thoại | Không ảnh hưởng đáng kể | – | NOT TESTED | – | Cần điện thoại | – | – |
