#!/usr/bin/env bash
# Chạy Gradle, giữ nguyên mã thoát và lưu log. Khi hỏng thì in lỗi thành annotation của GitHub.
# Dùng: scripts/ci/gradle.sh <tên log> <tham số Gradle...>
set -uo pipefail
cd "$(dirname "$0")/../.."
name=$1; shift
mkdir -p build/ci-logs
log="build/ci-logs/$name.log"
./gradlew --console=plain --continue "$@" 2>&1 | tee "$log"
status=${PIPESTATUS[0]}
[ "$status" -eq 0 ] || python3 scripts/ci/report.py errors "$log"
exit "$status"
