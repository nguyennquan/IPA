# Auto Play cho Minion Rush ReForged (Android)

App Android riêng, nhìn màn hình và vuốt thay người chơi. Không sửa APK của game, không đọc bộ nhớ, không cần root, không có quyền Internet.

**Trạng thái: chưa từng chạy với game thật.** Đã test bằng simulator, một clip thật dài 1,5 giây và một đường chạy tự vẽ trên máy ảo Android 9 và 13. Kết quả: [../docs/TEST_REPORT.md](../docs/TEST_REPORT.md). Hướng dẫn cài: [HUONG_DAN.md](HUONG_DAN.md).

## Cách hoạt động

1. `EyesService` lấy hình màn hình rộng 320 px bằng MediaProjection.
2. `core/` (Java thuần) trải từng làn thành một dải màu, dò sàn đi ra xa từ chân nhân vật; chỗ không giống sàn là vật cản. Theo dõi vật qua nhiều hình để tính lúc nó tới và loại của nó: nhảy qua (LOW), trượt dưới (BAR) hoặc phải tránh (TALL).
3. `Planner` chọn chuỗi thao tác cho vài giây tới. Làn hiện tại suy từ chuyển động ngang của camera; độ trễ tự đo trong lúc chạy.
4. `HandsService` gửi cú vuốt 50 ms bằng `dispatchGesture`, chỉ khi game ở phía trước, đường đang chuyển động và người dùng đã bật nút.

| Đường dẫn | Nội dung |
|---|---|
| `core/src` | Nhận diện và quyết định, không phụ thuộc Android |
| `core/test` | Unit test và simulator khép kín (`sim/`) |
| `app/` | App Android, minSdk 24, targetSdk 34 |
| `standin/` | Đường chạy tự vẽ để thử app trong máy ảo. **Không phải game**, trùng package với game nên không cài lên máy có game |
| `tools/Replay.java` | Chạy lại nhật ký zip lấy từ điện thoại trên PC |
| `dist/AutoPlay.apk` | Bản 0.1 đã build và ký, SHA-256 `04655f58454b05148d3c1892ef2fca9736414d3e38adcf0a43baee05d161eab6` |

## Build và test

Máy chạy: Linux x86_64, shell Bash, quyền user thường, JDK 21 (bản đã dùng). Đứng trong thư mục `autoplay-android`.

Test lõi, khoảng 2 phút với 4 core. `JUNIT_DIR` chứa `junit-4.13.2.jar` và `hamcrest-core-1.3.jar`. Cần thấy toàn dòng `PASS`; hai test trên clip thật bị bỏ qua nếu không có `CLIP`, vì repo không chứa hình của game.

```bash
JUNIT_DIR=/đường/dẫn/junit ./run_core_tests.sh
```

Build APK. Ba biến trỏ tới Android SDK (`platforms/android-34/android.jar`, `build-tools/34.0.0/aapt2`, `build-tools/34.0.0/lib/d8.jar`); `zipalign` và `apksigner` phải có trong `PATH`. Khóa ký tạo ở `~/.autoplay-keys`, ngoài repo; mất khóa thì phải gỡ app cũ mới cài được bản mới. Kết quả: `build/autoplay.apk` và SHA-256.

```bash
ANDROID_JAR=… AAPT2=… D8_JAR=… ./build.sh app
```

Phân tích zip từ điện thoại (chạy sau test lõi, dùng lại class đã build). In quyết định cũ và quyết định mới của từng hình:

```bash
javac -cp build/core -d build/tools tools/Replay.java
```

```bash
java -cp build/core:build/tools Replay autoplay-….zip
```

Zip từ điện thoại là dữ liệu của người dùng: không commit.
