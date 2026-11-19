#!/usr/bin/env bash
# PreToolUse(Bash|PowerShell): 운영 환경 접속과 되돌릴 수 없는 명령을 막는다.
# 두 도구 모두 tool_input.command에 명령 문자열을 담으므로 같은 검사를 쓴다.
# 막을 때는 stderr에 "이유 + 대안"을 쓰고 exit 2로 도구 호출을 거부한다.
# 문자열 검사만 한다(git·네트워크 호출 없음). 일반 명령을 느리게 만들지 않기 위해서다.
set -u

input="$(cat)"

block() {
  echo "$1" >&2
  exit 2
}

# command 읽기: jq → node 순서. 둘 다 없으면 검사할 수 없으므로 막는다(fail-closed).
if command -v jq >/dev/null 2>&1; then
  cmd="$(printf '%s' "$input" | jq -r '.tool_input.command // empty' 2>/dev/null)"
elif command -v node >/dev/null 2>&1; then
  cmd="$(printf '%s' "$input" | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(String((JSON.parse(s).tool_input||{}).command||""))}catch(e){}})' 2>/dev/null)"
else
  block "명령 검사를 할 수 없습니다(jq·node 없음). jq를 설치한 뒤 다시 시도하세요."
fi
[ -n "$cmd" ] || exit 0

# ; & | 줄바꿈으로 나눠 한 줄에 명령 하나씩 둔다. git push 옵션은 같은 명령 안에서만 본다.
segments="$(printf '%s\n' "$cmd" | tr ';&|' '\n\n\n')"

# 운영 호스트·DB (팀 명명 규칙)
if printf '%s\n' "$segments" | grep -Eiq 'eduhub-prod|prod-db'; then
  block "운영 환경(eduhub-prod, prod-db) 접속은 사람이 직접 한다. 개발·테스트는 .env의 DB_URL(eduhub), TEST_DB_URL(eduhub_test)을 사용"
fi

# Flyway clean (Gradle 태스크, CLI 둘 다)
if printf '%s\n' "$segments" | grep -Eiq 'flywayclean|(^|[[:space:]/])flyway([[:space:]].*)?[[:space:]]clean([[:space:]]|$)'; then
  block "flywayClean은 스키마와 데이터를 모두 지워 되돌릴 수 없다. 스키마 변경은 새 V{n}__설명.sql 마이그레이션으로 추가"
fi

push_segments="$(printf '%s\n' "$segments" | grep -E '(^|[[:space:]])git([[:space:]].*)?[[:space:]]push([[:space:]]|$)')"
if [ -n "$push_segments" ]; then
  # 강제 푸시: --force, --force-with-lease, -f, -uf 같은 묶음 옵션
  if printf '%s\n' "$push_segments" | grep -Eq '[[:space:]](--force([-=][^[:space:]]*)?|-[a-zA-Z]*f[a-zA-Z]*)([[:space:]]|$)'; then
    block "강제 푸시는 원격 이력을 덮어써 되돌릴 수 없다. 새 커밋으로 고치거나 git revert를 사용"
  fi
  # main 직접 푸시: main, +main, HEAD:main, refs/heads/main
  if printf '%s\n' "$push_segments" | grep -Eq '[[:space:]]\+?([^[:space:]]*:)?(refs/heads/)?main([[:space:]]|$)'; then
    block "main 직접 푸시 금지. 기능 브랜치(타입/설명)에 푸시하고 PR로 병합 (CLAUDE.md 공통 규칙)"
  fi
fi

exit 0
