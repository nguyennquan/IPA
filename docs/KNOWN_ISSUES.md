# Vấn đề còn lại

## Port iOS: chặn hoàn toàn

| # | Vấn đề | Ai gỡ được |
|---|---|---|
| 1 | Nội dung chơi không có trong APK (thiếu 1.304 texture và 73 script) | Tác giả mod cung cấp DLC hoặc mở server cho iOS |
| 2 | Server riêng có beta gate và nhận định danh theo chữ ký APK. Không giả mạo | Tác giả mod; tên hiển thị trong app là `Patapon888` |
| 3 | Không có macOS/Xcode/iOS SDK để build app host và ký | Người dùng: máy Mac |
| 4 | Không có iPhone để chạy và đọc crash log | Người dùng: iPhone iOS 16.7.x |
| 5 | Quyền phân phối: code và asset thuộc Gameloft/Universal, APK ký bằng chứng chỉ bên thứ ba | Chủ sở hữu quyền |

## Port iOS: kỹ thuật, chưa làm

1. Shim cho khoảng 128 import (NDK/EGL/OpenSL, variadic, struct, Linux-only).
2. JNI giả cho 54 class và phần Java tương ứng: vòng đời, bàn phím, WebView, billing → StoreKit, quảng cáo, Facebook, push.
3. Unwinder: `dl_iterate_phdr` phải trả về `.eh_frame_hdr` của image đã nhúng, nếu không C++ exception sẽ gọi `terminate`.
4. 12 lệnh `x18` (`ldaxr/stlxr`, `br x18`) và 77 chỗ canary cần xử lý hoặc xem tay (`build/report.json`).
5. Tăng tốc: hàm dùng nhiều `x18` chậm hơn vì mỗi lệnh thành 5–7 lệnh. Chưa đo trên thiết bị.
6. *Chưa kiểm chứng*: dyld iOS 16 chấp nhận dylib có nhiều segment r-x tự đặt tên; công cụ ký xử lý đúng file này.

## Auto Play (Android)

1. **Chưa chạy với game thật.** Mọi số liệu lấy từ simulator, đường chạy tự vẽ và 1,5 giây clip thật.
2. Nhận vật cản bằng màu. Phần cùng màu với sàn thì không thấy: trong clip, cột xanh chỉ lộ phần chân đỏ.
3. Khúc cua và hoa văn trên sàn có thể gây chuyển làn thừa. Trong clip còn một lần như vậy.
4. Hai vật cao liền nhau cần chuyển hai làn: simulator còn đụng 2,9% số hàng.
5. Chỉ hiểu đường chạy bộ 3 làn, màn hình dọc. Boss, đoạn bay, lái xe và minigame không được hỗ trợ.
6. Dưới khoảng 12 hình/giây thì né kém rõ rệt và không tự dò được điểm tụ.
7. Android 13 trở lên không hiện thông báo của app vì app không xin quyền đó. Tắt bằng nút **Dừng nhìn**.
8. Android bắt đồng ý ghi màn hình lại mỗi lần bật; Android 15 QPR1 trở lên tự dừng khi khóa máy.
9. Play Protect có thể chặn cài vì app xin quyền Hỗ trợ tiếp cận ([Google](https://developers.google.com/android/play-protect/warning-dev-guidance)). Từ 2027 Google áp dụng [xác minh nhà phát triển](https://developer.android.com/developer-verification) trên toàn cầu; app này chưa đăng ký.
10. Khóa ký nằm ngoài repo. Bản build ở máy khác có chữ ký khác, phải gỡ bản cũ trước khi cài.
