# Build, ký và kiểm thử

Bạn không cần tự build để dùng app: APK có sẵn trong Artifacts của GitHub Actions, cách tải nằm ở [README.md](README.md). Tài liệu này dành cho lúc bạn muốn sửa code, ký bằng khóa riêng hoặc tự chạy test.

## GitHub Actions

| Workflow | Khi nào chạy | Làm gì |
|---|---|---|
| [RR2 Auto Farmer - Build APK](.github/workflows/build-rr2-apk.yml) | Mỗi lần push lên `feature/rr2-auto-farmer` | Kiểm tra Gradle Wrapper và dependency, unit test, integration test, lint, build APK, kiểm tra chữ ký, package, phiên bản, ABI, quyền |
| [RR2 Auto Farmer - Emulator Tests](.github/workflows/test-rr2-emulator.yml) | Cùng lúc, chờ APK ở trên build xong | Tải đúng APK đó, đối chiếu SHA-256, cài lên Google Android Emulator (API 30, 33, 34, 35, 36, 37) và chạy test thiết bị |

| Artifact | Nội dung | Giữ |
|---|---|---|
| `RR2-Auto-Farmer-Android` | APK để cài và file `.sha256` | 30 ngày |
| `RR2-Auto-Farmer-Emulator-Test-Kit` | APK test và trình mô phỏng game. Chỉ để kiểm thử | 30 ngày |
| `RR2-Auto-Farmer-Test-Reports` | Báo cáo unit test, integration test, log build | 30 ngày |
| `RR2-Auto-Farmer-Lint-Reports` | Báo cáo Android Lint | 30 ngày |
| `RR2-Auto-Farmer-Emulator-API...` | Kết quả test thiết bị, ảnh, logcat, số đo | 30 ngày |

## Build trên máy của bạn

Cần: Git, JDK 17, Android SDK có `platforms;android-36` và `build-tools;36.0.0`. Cài Android Studio là đủ cả ba phần sau. Không cần quyền Administrator hay root.

### Windows, PowerShell

Lấy mã nguồn:

```powershell
git clone --branch feature/rr2-auto-farmer --single-branch https://github.com/nguyennquan/IPA.git
```

Chỉ cho Gradle biết SDK ở đâu. Đường dẫn dưới là mặc định của Android Studio, và chỉ có tác dụng trong cửa sổ PowerShell hiện tại:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
```

Build. Kết quả cần thấy là `BUILD SUCCESSFUL`:

```powershell
cd IPA; .\gradlew.bat :app:assembleDebug
```

### Linux hoặc macOS, Bash

```bash
git clone --branch feature/rr2-auto-farmer --single-branch https://github.com/nguyennquan/IPA.git
```

```bash
cd IPA && ANDROID_HOME="$HOME/Android/Sdk" ./gradlew :app:assembleDebug
```

Trên macOS, SDK của Android Studio nằm ở `$HOME/Library/Android/sdk`.

APK nằm ở `app/build/outputs/apk/debug/app-debug.apk`. Nối điện thoại đã bật USB debugging rồi cài, kết quả cần thấy là `Success`:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` nghĩa là bản đang cài được ký bằng khóa khác. Gỡ bản cũ rồi cài lại, hoặc dùng khóa cố định theo mục dưới.

## Ký bằng khóa cố định

Không có khóa riêng thì mỗi máy build tự tạo một debug key. APK vẫn cài được, nhưng bản sau không cài đè lên bản trước. Khóa cố định giải quyết việc này.

**Bước 1. Tạo khóa trên máy của bạn**, ở thư mục nằm ngoài repo. Lệnh chạy được cả trong PowerShell lẫn Bash, và sẽ hỏi mật khẩu; không gõ mật khẩu vào dòng lệnh:

```bash
keytool -genkeypair -v -keystore rr2-farmer.jks -alias rr2 -keyalg RSA -keysize 4096 -validity 10000
```

Giữ file này và mật khẩu ở nơi an toàn. Mất khóa thì không cập nhật đè được nữa, lộ khóa thì người khác ký được app giả danh bản của bạn.

**Bước 2. Đổi file khóa thành văn bản** để dán vào GitHub. PowerShell, kết quả nằm trong clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\rr2-farmer.jks")) | Set-Clipboard
```

**Bước 3. Thêm bốn secret** ở trang repo, Settings, Secrets and variables, Actions, New repository secret:

| Tên | Giá trị |
|---|---|
| `RR2_KEYSTORE_BASE64` | Nội dung clipboard ở bước 2 |
| `RR2_KEYSTORE_PASSWORD` | Mật khẩu keystore |
| `RR2_KEY_ALIAS` | `rr2` |
| `RR2_KEY_PASSWORD` | Mật khẩu của khóa. Với keystore tạo bằng lệnh trên thì giống mật khẩu keystore |

Từ lần push sau, workflow tự dùng khóa này. File khóa chỉ được tạo tạm trên máy build và bị xóa ở bước cuối. GitHub không cho xem lại giá trị secret và che nó trong log.

Muốn ký tương tự khi build trên máy bạn, đặt các biến môi trường `RR2_KEYSTORE_FILE`, `RR2_KEYSTORE_PASSWORD`, `RR2_KEY_ALIAS`, `RR2_KEY_PASSWORD` trước khi chạy Gradle.

`.gitignore` đã chặn `*.jks` và `*.keystore`, nhưng vẫn đừng đặt khóa trong thư mục repo.

## Chạy test

Các lệnh dưới dùng Bash. Trên Windows thay `./gradlew` bằng `.\gradlew.bat`.

Test trên JVM, không cần điện thoại hay emulator:

```bash
./gradlew :core:test :vision:test :simulator:testDebugUnitTest :core:integrationTest :vision:integrationTest
```

Vài test cần biểu tượng và font lấy từ game nên bị bỏ qua khi không có. Để chạy cả các test đó, giải nén APK chính của game trên máy bạn rồi đặt `RR2_ASSETS_DIR` trỏ vào thư mục `assets` bên trong. Đừng đưa thư mục này vào repo.

Lint:

```bash
./gradlew :app:lintDebug
```

### Test thiết bị trên emulator

Test thiết bị đổi cài đặt hệ thống (Trợ năng, độ phân giải, mức pin giả lập) rồi trả lại. Hãy dùng emulator hoặc máy thử, đừng dùng điện thoại hằng ngày. Script cần Linux hoặc macOS, `adb` và `python3`.

Build ba APK:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :simulator:assembleDebug
```

Gom vào một thư mục:

```bash
mkdir -p build/kit && cp app/build/outputs/apk/androidTest/debug/*.apk simulator/build/outputs/apk/debug/*.apk build/kit/ && cp app/build/outputs/apk/debug/app-debug.apk build/kit/RR2-Auto-Farmer-v1.0.0.apk
```

Chạy với emulator đang mở:

```bash
scripts/emulator/run_tests.sh build/kit build/device-tests
```

Dòng cuối cho biết số test đạt và hỏng; bản đầy đủ nằm trong `build/device-tests/summary.md`. Thêm tên nhóm vào cuối lệnh để chỉ chạy một phần: `app`, `farm` hoặc `recognition`; nhóm `stability` là bài farm liên tục 30 phút (trên GitHub Actions là 60), đổi thời lượng bằng biến `MINUTES`. Máy ảo không có tăng tốc phần cứng thì đặt `PATIENCE=10`.

### Chạy cùng game thật

Script này cài file XAPK mà bạn đã có, giữ nguyên trạng, rồi mở game và ghi lại 90 giây đầu. Máy phải chạy được thư viện ARM64: điện thoại, emulator trên máy Mac chip Apple, hoặc emulator có dịch lệnh ARM64.

```bash
scripts/emulator/install_game.sh "đường/dẫn/game.xapk" ../rr2-ket-qua
```

Ảnh và log thu được là nội dung của game và có thể chứa tên tài khoản, nên để ngoài repo như ví dụ trên.

## Cấu trúc thư mục

```text
app/          app Android: giao diện, dịch vụ, quyền, lưu trữ, test thiết bị
core/         quyết định và máy trạng thái, Kotlin thuần
vision/       nhận diện hình ảnh, OpenCV
simulator/    game mô phỏng, chỉ dùng cho test thiết bị
scripts/ci/       script của workflow build
scripts/emulator/ script chạy test thiết bị và cài game
gradle/       phiên bản thư viện (libs.versions.toml) và Gradle Wrapper
```
