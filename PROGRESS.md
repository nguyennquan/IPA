# Tiến độ

## Port iOS

| Phase | Trạng thái | Kết quả |
|---|---|---|
| 1. Phân tích APK | Xong (phân tích tĩnh) | `docs/REVERSE_ENGINEERING_REPORT.md` |
| 2. Port iOS | Một phần | Converter và loader xong; chưa có shim, JNI, app host, Xcode project |
| 3. Network | Tĩnh xong, kết nối bị chặn | `docs/NETWORK_TEST_REPORT.md` |
| 4. Tài nguyên | Tĩnh xong, tải thật bị chặn | `docs/RESOURCE_DOWNLOAD_REPORT.md` |
| 5–7. Chức năng, đồ họa, crash, hiệu năng | BLOCKED | Chưa có bản chạy được |
| 8. IPA | Chưa làm | Không tạo IPA giả hoặc rỗng |
| 9. Bàn giao | Một phần | Không có IPA, Xcode project, crash report, hướng dẫn cài đặt vì chưa có app |

Tiếp tục sau gián đoạn: chạy lại `./run_tests.sh <apk>`, rồi đọc `TODO.md`.

## Auto Play (Android)

| Bước | Trạng thái | Kết quả |
|---|---|---|
| Nhận diện đường, vật cản, chọn thao tác | Xong, 139 test đạt | `autoplay-android/core` |
| App Android | Xong bản 0.1, chạy trên Android 9 và 13 (máy ảo) | `autoplay-android/dist/AutoPlay.apk` |
| Hướng dẫn cài | Xong | `autoplay-android/HUONG_DAN.md` |
| Chơi trên game thật | **Chưa**, chờ người dùng test trên điện thoại Android | `docs/TEST_REPORT.md` AP-16 |

Tiếp tục sau gián đoạn: chạy `autoplay-android/run_core_tests.sh`, rồi phân tích zip người dùng gửi bằng `autoplay-android/tools/Replay.java`.
