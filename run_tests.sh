#!/usr/bin/env bash
# Chuyển libDespicableMe.so -> Mach-O và chạy mọi kiểm thử làm được trên Linux.
# Dùng: ./run_tests.sh /đường/dẫn/Minion_Rush_ReForged_V4.5_REFO.apk     (APK chỉ được đọc)
set -euo pipefail
apk=$(realpath "$1"); cd "$(dirname "$0")"; mkdir -p build
[ -x .venv/bin/python ] || { python3 -m venv .venv; .venv/bin/pip -q install -r requirements.txt; }
py=.venv/bin/python; so=build/libDespicableMe.so; dy=build/DespicableMe.dylib
unzip -p "$apk" lib/arm64-v8a/libDespicableMe.so > $so
echo "== convert";  $py tools/elf2macho.py $so $dy --report build/report.json
echo "== layout";   $py - $dy <<'P'
import lief, sys
m = lief.MachO.parse(sys.argv[1]).at(0); r = lief.MachO.check_layout(m)
print(r, m.build_version.platform, m.build_version.minos); sys.exit(not r[0])
P
echo "== loader";   gcc -O1 -Wall -Wextra -fsanitize=address,undefined -o build/test_loader tests/test_loader.c loader/elf_image.c
range=$($py tests/expected_relocs.py $so build/exp.bin)
ASAN_OPTIONS=detect_leaks=0 build/test_loader $dy build/exp.bin $range
echo "== patches (Unicorn)"; pids=()
for i in 0 1 2 3; do $py tests/test_patches.py $so $dy $i/4 & pids+=($!); done
rc=0; for p in "${pids[@]}"; do wait $p || rc=1; done
[ $rc = 0 ] && echo "ALL PASS" || echo "FAILED"; exit $rc
