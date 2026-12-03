#!/usr/bin/env bash
# PreToolUse(Edit|Write): 사람이 관리해야 하는 파일을 Claude가 수정하지 못하게 막는다.
# 막을 때는 stderr에 "이유 + 대신 할 일"을 쓰고 exit 2로 도구 호출을 거부한다.
set -u

input="$(cat)"

block() {
  echo "$1" >&2
  exit 2
}

# file_path 읽기: jq → node 순서. 둘 다 없으면 검사할 수 없으므로 막는다(fail-closed).
if command -v jq >/dev/null 2>&1; then
  file_path="$(printf '%s' "$input" | jq -r '.tool_input.file_path // empty' 2>/dev/null)"
elif command -v node >/dev/null 2>&1; then
  file_path="$(printf '%s' "$input" | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(String((JSON.parse(s).tool_input||{}).file_path||""))}catch(e){}})' 2>/dev/null)"
else
  block "보호 파일 검사를 할 수 없습니다(jq·node 없음). jq를 설치한 뒤 다시 시도하세요."
fi
[ -n "$file_path" ] || exit 0

# Windows 경로 정규화: \ → /, 비교는 소문자로 한다.
norm="${file_path//\\//}"
lower="$(printf '%s' "$norm" | tr '[:upper:]' '[:lower:]')"
base="${lower##*/}"

# 운영 설정
case "$base" in
  application-prod*.yml | application-prod*.yaml)
    block "운영 설정은 사람이 PR로만 수정. 개발은 application-dev.yml"
    ;;
esac

# 비밀 파일 (.env.example은 허용)
if [ "$base" != ".env.example" ]; then
  case "$base" in
    .env | .env.*)
      block "비밀 파일은 수정하지 않는다. .env.example에 변수 이름만"
      ;;
  esac
fi

# 이미 존재하는 Flyway 마이그레이션
case "$lower" in
  */db/migration/v*.sql)
    if [ -f "$norm" ]; then
      block "기존 마이그레이션은 수정 금지. 새 버전 파일 추가"
    fi
    ;;
esac

# OpenAPI 생성 코드
case "$lower" in
  *frontend/packages/api-client/src/generated/*)
    block "생성 코드. npm run generate:api 사용"
    ;;
esac

exit 0
