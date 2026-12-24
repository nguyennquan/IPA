# Minion Rush ReForged V4.5: port iOS 16 và Auto Play cho Android

| Phần | Trạng thái |
|---|---|
| Port Android → iOS | **CHƯA có IPA, game CHƯA chạy trên iOS.** Có kết quả phân tích APK và phần nền (chuyển ELF → Mach-O), đã kiểm thử trên Linux. Lý do: [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md) |
| [Auto Play](autoplay-android/README.md) cho Android | Có [APK](autoplay-android/dist/AutoPlay.apk), chạy trên Android 9 và 13 với đường chạy thử. **CHƯA chạy với game thật.** [Hướng dẫn cài](autoplay-android/HUONG_DAN.md) |

| Đường dẫn | Nội dung |
|---|---|
| `tools/elf2macho.py` | Chuyển `.so` ARM64 Android thành Mach-O dylib iOS, vá `x18` và `TPIDR_EL0` |
| `loader/elf_image.[ch]` | Áp dụng relocation ELF lúc runtime, chỉ ghi vùng RW (không cần JIT) |
| `tests/`, `run_tests.sh` | Đối chiếu relocation và kiểm thử vi sai bằng Unicorn |
| `autoplay-android/` | App Auto Play: mã nguồn, test, build riêng |
| `docs/` | Báo cáo phân tích, test, network, tài nguyên, vấn đề còn lại |
| `PROGRESS.md`, `TODO.md` | Tiến độ và việc tiếp theo |

## Build và test phần port iOS

Máy chạy: Linux x86_64 hoặc WSL2, shell Bash, quyền user thường. Cần `gcc`, `unzip`,
`python3` có `venv`, và khoảng 1 phút. APK chỉ được đọc.

```bash
./run_tests.sh /đường/dẫn/Minion_Rush_ReForged_V4.5_REFO.apk
```

Kết quả cần thấy: `mismatch=0`, bốn dòng `"failures": 0`, cuối cùng là `ALL PASS`.
Output là `build/DespicableMe.dylib`, chưa ký và chưa có shim nên **không cài hay chạy được**.

Repo không chứa APK, `.so`, dylib, asset hay hình **của game**: đó là nội dung của Gameloft/Universal và của
tác giả mod. `.gitignore` chặn sẵn các loại này và zip nhật ký từ điện thoại. Người dùng tự cung cấp APK của game.
`autoplay-android/dist/AutoPlay.apk` là app tự viết, không chứa gì của game.
