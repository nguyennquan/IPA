# Vấn đề còn lại

## Chặn hoàn toàn

| # | Vấn đề | Ai gỡ được |
|---|---|---|
| 1 | Nội dung chơi không có trong APK (thiếu 1.304 texture và 73 script) | Tác giả mod cung cấp DLC hoặc mở server cho iOS |
| 2 | Server riêng có beta gate và nhận định danh theo chữ ký APK. Không giả mạo | Tác giả mod; tên hiển thị trong app là `Patapon888` |
| 3 | Không có macOS/Xcode/iOS SDK để build app host và ký | Người dùng: máy Mac |
| 4 | Không có iPhone để chạy và đọc crash log | Người dùng: iPhone iOS 16.7.x |
| 5 | Quyền phân phối: code và asset thuộc Gameloft/Universal, APK ký bằng chứng chỉ bên thứ ba | Chủ sở hữu quyền |

## Kỹ thuật, chưa làm

1. Shim cho khoảng 128 import (NDK/EGL/OpenSL, variadic, struct, Linux-only).
2. JNI giả cho 54 class và phần Java tương ứng: vòng đời, bàn phím, WebView, billing → StoreKit, quảng cáo, Facebook, push.
3. Unwinder: `dl_iterate_phdr` phải trả về `.eh_frame_hdr` của image đã nhúng, nếu không C++ exception sẽ gọi `terminate`.
4. 12 lệnh `x18` (`ldaxr/stlxr`, `br x18`) và 77 chỗ canary cần xử lý hoặc xem tay (`build/report.json`).
5. Tăng tốc: hàm dùng nhiều `x18` chậm hơn vì mỗi lệnh thành 5–7 lệnh. Chưa đo trên thiết bị.
6. *Chưa kiểm chứng*: dyld iOS 16 chấp nhận dylib có nhiều segment r-x tự đặt tên; công cụ ký xử lý đúng file này.
