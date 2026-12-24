# Minion Rush ReForged V4.5: nghiên cứu port Android → iOS 16

**Trạng thái: CHƯA có IPA và game CHƯA chạy trên iOS.** Repo chứa kết quả phân tích APK
và phần nền của hướng port (chuyển ELF → Mach-O), đã kiểm thử trên Linux.
Lý do chưa thể có IPA: [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md).

| Đường dẫn | Nội dung |
|---|---|
| `tools/elf2macho.py` | Chuyển `.so` ARM64 Android thành Mach-O dylib iOS, vá `x18` và `TPIDR_EL0` |
| `loader/elf_image.[ch]` | Áp dụng relocation ELF lúc runtime, chỉ ghi vùng RW (không cần JIT) |
| `tests/`, `run_tests.sh` | Đối chiếu relocation và kiểm thử vi sai bằng Unicorn |
| `docs/` | Báo cáo phân tích, test, network, tài nguyên, vấn đề còn lại |
| `PROGRESS.md`, `TODO.md` | Tiến độ và việc tiếp theo |

## Build và test

Máy chạy: Linux x86_64 hoặc WSL2, shell Bash, quyền user thường. Cần `gcc`, `unzip`,
`python3` có `venv`, và khoảng 1 phút. APK chỉ được đọc.

```bash
./run_tests.sh /đường/dẫn/Minion_Rush_ReForged_V4.5_REFO.apk
```

Kết quả cần thấy: `mismatch=0`, bốn dòng `"failures": 0`, cuối cùng là `ALL PASS`.
Output là `build/DespicableMe.dylib`, chưa ký và chưa có shim nên **không cài hay chạy được**.

Repo không chứa APK, `.so`, dylib hay asset (`.gitignore` chặn sẵn): đó là nội dung của
Gameloft/Universal và của tác giả mod. Người dùng tự cung cấp APK.
