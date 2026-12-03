#!/usr/bin/env bash
# PostToolUse(Edit|Write): Claude가 수정한 파일을 자동 포맷한다.
# 포맷 도구가 없거나 실패해도 작업을 막지 않는다(항상 exit 0).
set -u

input="$(cat)"
command -v jq >/dev/null 2>&1 || exit 0
file_path="$(printf '%s' "$input" | jq -r '.tool_input.file_path // empty' 2>/dev/null)"
[ -n "$file_path" ] || exit 0

file_path="${file_path//\\//}"   # Windows 경로(C:\...)의 \ 를 / 로
root="${CLAUDE_PROJECT_DIR:-$(cd "$(dirname "$0")/../.." && pwd)}"

case "$file_path" in
  *.java)
    (cd "$root/backend" && ./gradlew spotlessApply -q) >/dev/null 2>&1
    ;;
  *.ts|*.tsx)
    prettier="$root/frontend/node_modules/.bin/prettier"
    [ -x "$prettier" ] && (cd "$root/frontend" && "$prettier" --write "$file_path") >/dev/null 2>&1
    ;;
esac
exit 0
