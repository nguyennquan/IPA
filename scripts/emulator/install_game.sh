#!/usr/bin/env bash
# Cài Royal Revolt 2 từ file XAPK bạn có sẵn lên emulator hoặc máy thử, mở game rồi ghi lại game chạy tới đâu.
# Chỉ giải nén và cài nguyên trạng bằng `adb install-multiple`: không sửa, không ký lại, không tải gì từ mạng.
#
# Dùng:   scripts/emulator/install_game.sh <file .xapk> <thư mục kết quả>
# Lưu ý:  ảnh và log thu được là nội dung của game, chỉ giữ trên máy bạn, đừng commit.
set -euo pipefail
xapk=$1; out=$2
game=com.flaregames.rrtournament
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$out"

echo "SHA-256: $(sha256sum "$xapk" | cut -d' ' -f1)" | tee "$out/game.txt"
unzip -tq "$xapk"
unzip -qq -d "$work" "$xapk" '*.apk'
find "$work" -name '*.apk' -printf '%f %s byte\n' | sort | tee -a "$out/game.txt"

adb wait-for-device
abis=$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')
echo "ABI của máy: $abis" | tee -a "$out/game.txt"
for split in "$work"/config.arm*.apk; do
  abi=$(basename "$split" .apk); abi=${abi#config.}; abi=${abi//_/-}
  # `arm64-v8a` trong tên split được viết là `arm64_v8a`.
  if [[ ,$abis, != *,"$abi",* ]]; then
    echo "Máy này không chạy được thư viện native $abi của game. Hãy dùng thiết bị ARM64 hoặc emulator có dịch lệnh ARM64." | tee -a "$out/game.txt"
    exit 1
  fi
done

adb install-multiple -r "$work"/*.apk | tee -a "$out/game.txt"
adb shell dumpsys package "$game" | tr -d '\r' | grep -E 'versionName|versionCode|primaryCpuAbi|splits' | tee -a "$out/game.txt"

adb logcat -c
adb shell am start -W -n "$game/com.keenflare.rrtournament.RRActivity" | tr -d '\r' | tee -a "$out/game.txt"
for second in 30 60 90; do
  sleep 30
  adb exec-out screencap -p > "$out/game-${second}s.png"
done
adb logcat -d -v threadtime > "$out/game-logcat.txt"
if adb shell pidof "$game" > /dev/null; then echo "Sau 90 giây game vẫn chạy" | tee -a "$out/game.txt"; else echo "Sau 90 giây game không còn chạy" | tee -a "$out/game.txt"; fi
grep -hE "FATAL EXCEPTION|Fatal signal|ANR in $game|UnsatisfiedLinkError|UnknownHostException|SSLHandshake" "$out/game-logcat.txt" | sort | uniq -c | sort -rn | head -20 | tee -a "$out/game.txt" || true
