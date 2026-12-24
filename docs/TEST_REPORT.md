# Báo cáo kiểm thử

Môi trường: Ubuntu x86_64 trên cloud. Không có macOS, Xcode, iOS SDK, simulator, iPhone hay Android emulator (`/dev/kvm` không tồn tại).
**Chưa test nào chạy game.** Các PASS dưới đây chỉ nói về converter và loader.

## Đã chạy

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

## Chức năng game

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
