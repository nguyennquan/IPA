#!/usr/bin/env bash
# Chờ workflow build APK của đúng commit này chạy xong rồi in ra "run=<id>". Build hỏng thì dừng với mã lỗi.
# Dùng trong GitHub Actions; cần GH_TOKEN, GITHUB_REPOSITORY và GITHUB_SHA.
set -euo pipefail
runs="repos/$GITHUB_REPOSITORY/actions/workflows/build-rr2-apk.yml/runs?head_sha=$GITHUB_SHA&per_page=1"
for _ in $(seq 1 120); do
  read -r id status conclusion < <(gh api "$runs" --jq '.workflow_runs[0] // {} | "\(.id) \(.status) \(.conclusion)"') || true
  if [ "${status:-}" = completed ]; then
    [ "$conclusion" = success ] || { echo "::error title=Không có APK để kiểm thử::Workflow build kết thúc với kết quả $conclusion" >&2; exit 1; }
    echo "run=$id"
    exit 0
  fi
  sleep 30
done
echo "::error title=Không có APK để kiểm thử::Chờ quá 60 phút mà workflow build chưa xong" >&2
exit 1
