#!/usr/bin/env bash
# Kiểm tra một APK thật: có nội dung, chữ ký hợp lệ, đúng package, phiên bản, SDK, ABI và quyền.
# Dùng: scripts/ci/verify_apk.sh <tệp apk> <tệp kết quả .properties>
# Biến môi trường EXPECT_ABIS đổi danh sách ABI mong đợi (mặc định: "arm64-v8a x86_64").
set -euo pipefail
apk=$1; out=$2
fail() { echo "::error title=APK không đạt::$*"; exit 1; }

tool() { # ưu tiên build-tools mới nhất của Android SDK, không có thì tìm trong PATH
  local sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}} found=""
  if [ -n "$sdk" ]; then found=$(find "$sdk/build-tools" -maxdepth 2 -name "$1" 2>/dev/null | sort -V | tail -1); fi
  [ -n "$found" ] || found=$(command -v "$1") || fail "không tìm thấy công cụ $1"
  echo "$found"
}

[ -s "$apk" ] || fail "không có tệp $apk hoặc tệp rỗng"
unzip -tq "$apk" >/dev/null || fail "tệp APK bị hỏng"

certs=$("$(tool apksigner)" verify --verbose --print-certs "$apk") || fail "chữ ký không hợp lệ"
signer=$(sed -n 's/^\(V[0-9.]* \)\{0,1\}[Ss]igner.* certificate SHA-256 digest: //p' <<<"$certs" | head -1)
[ -n "$signer" ] || fail "không đọc được chứng thư ký"

badging=$("$(tool aapt2)" dump badging "$apk")
value() { sed -n "$1" <<<"$badging" | head -1; }
package=$(value "s/^package: name='\([^']*\)'.*/\1/p")
version=$(value "s/^package:.* versionName='\([^']*\)'.*/\1/p")
code=$(value "s/^package:.* versionCode='\([^']*\)'.*/\1/p")
min=$(value "s/^\(minSdkVersion\|sdkVersion\):'\([^']*\)'.*/\2/p")
target=$(value "s/^targetSdkVersion:'\([^']*\)'.*/\1/p")
label=$(value "s/^application-label:'\([^']*\)'.*/\1/p")
debuggable=$(grep -q '^application-debuggable' <<<"$badging" && echo có || echo không)
abis=$(unzip -Z1 "$apk" | sed -n 's#^lib/\([^/]*\)/.*#\1#p' | sort -u | xargs)

[ "$package" = com.nguyennquan.rr2autofarmer ] || fail "package là '$package'"
[ "$version" = 1.0.0 ] || fail "versionName là '$version'"
[ "$min" = 26 ] || fail "minSdk là '$min'"
[ "$label" = "RR2 Auto Farmer" ] || fail "tên ứng dụng là '$label'"
[ "$abis" = "${EXPECT_ABIS:-arm64-v8a x86_64}" ] || fail "ABI là '$abis'"

# App chỉ xử lý ảnh trên máy, nên không được có quyền ra mạng dù thư viện nào xin.
permissions=$(sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" <<<"$badging" | sort -u)
for banned in android.permission.INTERNET android.permission.SYSTEM_ALERT_WINDOW android.permission.READ_EXTERNAL_STORAGE; do
  if grep -qx "$banned" <<<"$permissions"; then fail "APK xin quyền $banned"; fi
done
if unzip -Z1 "$apk" | grep -qiE '\.(ntx|smodel|locatext|xapk|apk)$'; then fail "APK chứa tệp của game"; fi

cat > "$out" <<END
Tệp=$(basename "$apk")
Kích thước=$(stat -c %s "$apk") byte
SHA-256=$(sha256sum "$apk" | cut -d' ' -f1)
Package=$package
Phiên bản=$version ($code)
minSdk=$min
targetSdk=$target
ABI=$abis
Debuggable=$debuggable
Chứng thư ký SHA-256=$signer
Quyền=$(xargs <<<"${permissions//android.permission./}")
Commit=${GITHUB_SHA:-$(git -C "$(dirname "$0")" rev-parse HEAD)}
END
cat "$out"
