#!/usr/bin/env bash
# Stop: 응답을 마칠 때 backend/src가 바뀌었으면 테스트를 돌린다.
# 실패하면 {"decision":"block","reason":...}를 stdout으로 내보내 Claude가 멈추지 않고 고치게 한다.
# 훅 자체가 실패하면 막지 않는다(exit 0).
set -u

input="$(cat)"
root="${CLAUDE_PROJECT_DIR:-$(cd "$(dirname "$0")/../.." && pwd)}"

# JSON 도구: jq → node 순서
if command -v jq >/dev/null 2>&1; then
  parser=jq
elif command -v node >/dev/null 2>&1; then
  parser=node
else
  exit 0
fi

# 1. 이미 Stop 훅 때문에 이어서 작업 중이면 다시 막지 않는다(무한 반복 방지).
if [ "$parser" = jq ]; then
  active="$(printf '%s' "$input" | jq -r '.stop_hook_active // false' 2>/dev/null)"
else
  active="$(printf '%s' "$input" | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(String(JSON.parse(s).stop_hook_active===true))}catch(e){process.stdout.write("false")}})' 2>/dev/null)"
fi
[ "$active" = "true" ] && exit 0

# 2. 백엔드 소스가 바뀌지 않았으면 테스트하지 않는다.
cd "$root" || exit 0
[ -n "$(git status --porcelain -- backend/src 2>/dev/null)" ] || exit 0

# 2-1. 다른 Gradle 테스트(서브에이전트 등)가 이미 돌고 있으면 겹쳐 돌리지 않는다.
#      겹치면 빌드 파일 락과 DB 연결 슬롯이 충돌해 엉뚱한 실패가 난다. 그쪽이 테스트하고 있으므로 건너뛴다.
gradle_tests_running() {
  if command -v pgrep >/dev/null 2>&1; then
    pgrep -f 'Gradle Test Executor' >/dev/null 2>&1 && return 0
  fi
  if command -v powershell.exe >/dev/null 2>&1; then
    n="$(powershell.exe -NoProfile -NonInteractive -Command \
      "@(Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -like '*Gradle Test Executor*' }).Count" \
      2>/dev/null | tr -d '\r')"
    [ "${n:-0}" -gt 0 ] 2>/dev/null && return 0
  fi
  return 1
}
gradle_tests_running && exit 0

# 3. 테스트 실행
out="$(cd backend && ./gradlew test -q 2>&1)" && exit 0

# 4. 실패 줄만 20줄.
#    -q 출력에는 테스트 이름이 없으므로 JUnit 결과 XML에서 "클래스 > 메서드 FAILED: 메시지"를 만든다.
#    컴파일 오류처럼 해당 줄이 하나도 없으면 마지막 20줄.
xml_failures="$(awk '
  /<testcase / {
    match($0, /name="[^"]*"/);      n = substr($0, RSTART + 6, RLENGTH - 7)
    match($0, /classname="[^"]*"/); c = substr($0, RSTART + 11, RLENGTH - 12); sub(/.*\./, "", c)
  }
  /<failure / {
    m = ""; if (match($0, /message="[^"]*"/)) m = substr($0, RSTART + 9, RLENGTH - 10)
    print c " > " n " FAILED: " substr(m, 1, 200)
  }' backend/build/test-results/test/*.xml 2>/dev/null \
  | sed -e 's/&quot;/"/g' -e 's/&lt;/</g' -e 's/&gt;/>/g' -e "s/&apos;/'/g" -e 's/&#1[03];/ /g' -e 's/  */ /g' -e 's/&amp;/\&/g')"
lines="$(printf '%s\n%s\n' "$xml_failures" "$out" | grep -E 'FAILED|Exception' | head -n 20)"
[ -n "$lines" ] || lines="$(printf '%s\n' "$out" | tail -n 20)"
reason="백엔드 테스트가 실패했습니다(cd backend && ./gradlew test). 원인을 고치고 다시 테스트하세요.
$lines"

if [ "$parser" = jq ]; then
  jq -cn --arg r "$reason" '{decision:"block",reason:$r}'
else
  printf '%s' "$reason" | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>process.stdout.write(JSON.stringify({decision:"block",reason:s})))'
fi
exit 0
