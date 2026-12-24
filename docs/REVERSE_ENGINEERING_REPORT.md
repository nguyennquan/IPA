# Báo cáo reverse engineering

Mọi số liệu đo trực tiếp từ APK, SHA-256
`9ef6a4bff32f654089e1833513f0e056757f38e054779038fa29eca279fdcd3b`. Suy luận được ghi rõ là *giả thuyết*.

## 1. Nhận dạng

| Mục | Giá trị |
|---|---|
| Package / version | `com.gameloft.android.REFO.GloftDMHM`, 5.7.0h (57026) |
| SDK | min 14, target 28; OpenGL ES 2.0 |
| Bản gốc | Minion Rush của Gameloft; Crashlytics ghi build ngày 14/08/2018 |
| Chữ ký | v1+v2+v3, CN `Minion Rush Reforged`, tạo 06/08/2026: **không phải chứng chỉ của Gameloft** |
| CPU | chỉ `arm64-v8a` |
| Engine | Engine C++ nội bộ của Gameloft, **không phải Unity** (Unity chỉ xuất hiện dưới dạng SDK quảng cáo) |
| Thư viện trong engine | Vox (audio), Clara (script `.blibclara`), Lua 5.1.4, FreeType, HarfBuzz, LZHAM, libcurl, OpenSSL 1.0.2m-dev, asio, boost, pugixml |

## 2. Native libraries

| File | Kích thước | Vai trò | Hướng xử lý |
|---|---|---|---|
| `libDespicableMe.so` | 26,8 MB, 83.317 hàm | Toàn bộ game | Tái sử dụng mã máy qua converter |
| `libreforged.so` | 232 KB | Lớp mod: gắn vào địa chỉ cố định của game, ép libcurl dùng CA bundle riêng và bật xác minh TLS | Viết lại phần CA cho iOS |
| `libgenerator.so` | 690 KB | Sinh device ID (`HDIDFV`) | Viết lại |
| `libcrashlytics.so` | 297 KB | Crash reporting | Thay bằng cơ chế iOS |

`libDespicableMe.so` export 92 hàm `Java_*`, tham chiếu 54 class qua JNI và import 527 symbol:

| Nhóm import | Số lượng | Trên iOS |
|---|---:|---|
| OpenGL ES 2 | 144 | Có qua EAGL (deprecated); `glMapBufferOES`, `glShaderBinary` cần kiểm tra riêng |
| EGL, OpenSL ES, NDK (`AAsset`, `ANativeWindow`, `ASensor`, `ALooper`, log) | 49 | Phải viết shim |
| Hàm variadic/`printf`/`scanf` | 16 | Phải viết shim: Apple truyền variadic qua stack, Android qua thanh ghi |
| Khác layout struct, hằng số hoặc `long double` (pthread, stat, socket, `strtold`…) | 54 | Phải viết shim |
| Chỉ có trên Linux/bionic (`epoll`, `eventfd`, `dl_iterate_phdr`…) | 9 | Phải giả lập |
| libc/libm/zlib khác | 255 | *Giả thuyết*: dùng trực tiếp được; chưa đối chiếu với iOS SDK |

## 3. DEX

`classes.dex` có 9.456 class, `classes2.dex` có 802; phần lớn là SDK Google, Facebook, Vungle,
ironSource, Unity Ads, Crashlytics. Phần riêng của mod là các class `Reforged*`:

| Class | Chức năng thấy trong mã |
|---|---|
| `ReforgedApkId` | Đọc ID nhúng trong APK Signing Block và hash chứng chỉ ký, nối vào chuỗi "carrier" |
| `ReforgedBeta` | Hỏi `/reforged/v4gate?i=<installId>`; nhận `hold` thì báo *"You are not a beta tester"* và thoát game |
| `ReforgedGuard` | Xóa file mod lạ theo kích thước và SHA-256 |
| `ReforgedTransfer` | Nhập mã chuyển save qua `/reforged/claim` |
| `ReforgedAds`, `ReforgedAdPing` | Phát video trong APK thay quảng cáo, báo `/reforged/ad_watched` |
| `ReforgedIdent`, `Crash`, `Intro`, `Fps`, `Orient`, `Keys`, `Cache` | Định danh, crash upload, intro, tần số quét, xoay, phím, xóa cache |

## 4. Assets (138 MB)

| Loại | Định dạng | Trên iOS |
|---|---|---|
| Texture | 362 file PVR v3 (đuôi `.tga`): 299 ETC1, 63 RGBA8888 | ETC1 nạp được dưới dạng ETC2 RGB8 (GLES3/Metal), cần đổi internal format |
| Shader | 139 XML chứa GLSL ES (GLES2) | Dùng lại với GLES; muốn Metal phải dịch. Có sẵn `_inc_staticobjuber_ios.fs` |
| Audio | 119 Musepack (`.mpc`), 9 Vox (`.vxn`), 1 MP3 | Decoder nằm trong engine; chỉ cần thay đầu ra audio |
| Model/anim | 21 `.pig`, 16 `.anim` | Engine tự đọc |
| Particle, collision | 1.182 `.ps`, 98 `.coll` | Engine tự đọc |

APK **không có đủ nội dung để chơi**; xem [RESOURCE_DOWNLOAD_REPORT.md](RESOURCE_DOWNLOAD_REPORT.md).

## 5. Khả năng chạy mã máy Android trên iOS

| Vấn đề | Đo được | Kết quả |
|---|---|---|
| W^X, không JIT | 86.051 relocation, **0** nằm trong vùng code | Khả thi; loader đã viết và đối chiếu 100% |
| Trang nhớ 16 KB | Segment căn 64 KB | Khả thi, giữ nguyên khoảng cách text–data |
| Stack canary đọc `TPIDR_EL0` (bionic) | 4.647 lệnh | Đã đổi 4.646 lệnh thành `adrp` tới trang TLS giả (1 lệnh nằm ngoài phạm vi hàm, giữ nguyên); 77 chỗ phân tích tĩnh chưa kết luận được |
| `x18` bị Apple dành riêng | 7.624 lệnh trong 606 hàm | 7.603 lệnh đã vá bằng trampoline; còn 12 lệnh trong hàm và 9 mẫu nằm ngoài hàm |
| Syscall trực tiếp | 3 mẫu `svc`, đều ngoài phạm vi hàm | *Giả thuyết*: là dữ liệu |

Chi tiết `x18`: compiler chỉ dùng nó khi đã hết `x9..x15`, nên đổi tên thanh ghi gần như không áp dụng
được (13/7.624 lệnh). Giải pháp là lưu "x18 ảo" ở `[sp,#-16]` và dời ô nhớ này khi SP thay đổi.

## 6. Kết luận khả thi

- **Mã native**: port được về nguyên tắc; các rào cản cấp mã máy đã xử lý gần hết.
- **Phần còn thiếu để khởi động**: shim cho khoảng 128 import, môi trường JNI giả cho 54 class, app host iOS.
- **Phần không tự giải quyết được**: nội dung gameplay và server do tác giả mod kiểm soát,
  và việc build/chạy thử cần macOS + iPhone.
