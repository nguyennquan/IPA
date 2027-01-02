#!/usr/bin/env bash
# Cài app, APK test và trình mô phỏng game lên thiết bị đang nối qua adb, rồi chạy các test thiết bị.
# Mỗi lớp test chạy trong một tiến trình riêng, nên lớp này hỏng không kéo theo lớp khác.
#
# Dùng:   scripts/emulator/run_tests.sh <thư mục APK> <thư mục kết quả> [nhóm]
# Nhóm:   app          giao diện, quyền, ghi màn hình, cử chỉ, cửa sổ nổi, căn chỉnh, lưu trữ
#         farm         vòng lặp farm và các sự cố giữa chừng
#         recognition  tốc độ và độ chính xác nhận diện
#         all          cả ba nhóm trên (mặc định)
#         stability    farm liên tục trong MINUTES phút
# Cần:    adb, python3, và một emulator hoặc máy thử. Test đổi cài đặt hệ thống của máy (Trợ năng, độ phân giải, pin
#         giả lập) rồi trả lại, vì vậy đừng chạy trên máy đang dùng hằng ngày.
# Biến:   PATIENCE  nhân mọi thời gian chờ trên máy chậm (mặc định 1)
#         MINUTES   thời lượng của nhóm stability (mặc định 30)
#         ONLY      chỉ chạy các lớp khớp biểu thức này, ví dụ ONLY=OverlayTest
#         LIMIT_MINUTES  tổng thời gian cho mọi test (mặc định 100); hết giờ thì dừng để còn kịp viết báo cáo
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
apks=$1; out=$2; group=${3:-all}
app=com.nguyennquan.rr2autofarmer
rm -rf "$out"; mkdir -p "$out/raw"

adb wait-for-device
prop() { adb shell getprop "$1" | tr -d '\r'; }
api=$(prop ro.build.version.sdk)
{
  echo "Android $(prop ro.build.version.release) (API $api), $(prop ro.product.model), $(prop ro.product.cpu.abilist)"
  echo "CPU: $(adb shell nproc | tr -d '\r') nhân"
  adb shell cat /proc/meminfo | tr -d '\r' | head -1
  adb shell wm size | tr -d '\r'
  adb shell wm density | tr -d '\r'
  adb shell df -h /data | tr -d '\r' | tail -1
} | tee "$out/device.txt"

one() { find "$apks" -name "$1" | head -1; }
# Trình mô phỏng được cài ở chế độ mọi app đều thấy, để không phải khai báo tên nó trong app phát hành.
visible=(); [ "$api" -lt 30 ] || visible=(--force-queryable)
adb install -r -t "$(one 'RR2-Auto-Farmer-v*.apk')" &&
  adb install -r -t "$(one '*androidTest*.apk')" &&
  adb install -r -t "${visible[@]}" "$(one 'simulator-*.apk')" || { echo "::error title=Emulator API $api::Không cài được APK"; exit 1; }
adb shell dumpsys package "$app" | tr -d '\r' | grep -E 'versionName|versionCode|primaryCpuAbi|firstInstallTime' | tee -a "$out/device.txt"
installed=$(adb shell pm path "$app" | tr -d '\r' | head -1); installed=${installed#package:}
echo "Dung lượng sau khi cài: $(adb shell du -sh "${installed%/*}" 2>/dev/null | tr -d '\r' | cut -f1)" | tee -a "$out/device.txt"

# Máy ảo vừa bật còn bận nên app của hệ thống hay bị báo "không phản hồi", và hộp thoại đó che mất app đang thử.
# Cài đặt này chỉ có hiệu lực sau một lần đổi cấu hình màn hình. ANR của chính app vẫn bị bắt qua logcat.
adb shell settings put global hide_error_dialogs 1
adb shell wm density 400; sleep 5; adb shell wm density reset; sleep 15

adb logcat -G 16M; adb logcat -c
adb logcat -v threadtime > "$out/logcat.txt" & logger=$!
adb shell run-as "$app" rm -rf files/test-evidence

ends=$((SECONDS + ${LIMIT_MINUTES:-100} * 60))
run() { # run <tên lần chạy> <lớp hoặc lớp#test> [tham số thêm cho am instrument]
  local name=$1 class=$2; shift 2
  if [ -n "${ONLY:-}" ] && ! [[ $class =~ $ONLY ]]; then return; fi
  echo "$(date +%T) $name"
  local left=$((ends - SECONDS))
  if [ "$left" -lt 60 ]; then echo "Hết thời gian trước khi chạy tới đây" > "$out/raw/$name.txt"; return; fi
  # `am instrument` buộc dừng app trước khi chạy. Nếu lúc đó hệ thống đang kết nối dịch vụ Trợ năng của app thì
  # Android kẹt lại ở bước kết nối, nên phải tắt dịch vụ trước; từng test sẽ tự bật lại.
  adb shell settings delete secure enabled_accessibility_services > /dev/null; sleep 2
  timeout "$left" adb shell am instrument -w -r -e class "$app.$class" -e patience "${PATIENCE:-1}" "$@" \
    "$app.test/$app.testing.SimulationTestRunner" > "$out/raw/$name.txt" 2>&1
}

has() { [ "$group" = "$1" ] || [ "$group" = all ]; }
if has recognition; then
  run SpeedTest vision.SpeedTest
  run RecognitionTest vision.RecognitionTest
fi
if has app; then
  run RestartTest-write 'settings.RestartTest#writes' -e restart write
  run RestartTest-read 'settings.RestartTest#readsBack' -e restart read
  for class in ui.AppScreensTest capture.LatestPictureTest capture.CaptureTest accessibility.GestureTest overlay.OverlayTest calibration.CalibrationTest; do
    run "${class##*.}" "$class"
  done
fi
if has farm; then
  run FarmLoopTest automation.FarmLoopTest
  run InterruptionTest automation.InterruptionTest
fi
if [ "$group" = stability ]; then
  run StabilityTest automation.StabilityTest -e minutes "${MINUTES:-30}"
fi

adb exec-out run-as "$app" tar -c -C files test-evidence | tar -x -C "$out" 2>/dev/null || echo "Không có số đo nào được lưu"
kill "$logger"
python3 "$here/device_report.py" "$out" "API $api, $group"
