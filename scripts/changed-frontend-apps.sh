#!/usr/bin/env bash
# 배포할 프론트 앱을 JSON 배열로 골라 apps=[...] 를 출력한다 (MFE-06 T7, GitHub Actions output용).
# 순서: remote 먼저, shell 마지막.
# 환경 변수: EVENT, INPUT_APP(all|shell|course-mfe|enrollment-mfe), BASE, GITHUB_SHA(없으면 HEAD)
# BASE: 이 워크플로의 마지막 성공한 push 실행의 head SHA. github.event.before를 쓰지 않는 이유:
# concurrency로 대기 run이 취소되거나 앞 run이 실패하면 그 사이 커밋의 앱 변경이 영영 배포되지 않는다.
# 마지막 성공 배포 이후 전체를 비교하면 안전한 상위 집합이 된다. BASE가 없으면 셋 다 배포한다.
set -euo pipefail

EVENT="${EVENT:-}"
INPUT_APP="${INPUT_APP:-all}"
BASE="${BASE:-}"
SHA="${GITHUB_SHA:-HEAD}"

ALL='["course-mfe","enrollment-mfe","shell"]'

emit() {
  echo "apps=$1"
}

if [ "$EVENT" = "workflow_dispatch" ]; then
  case "$INPUT_APP" in
    all) emit "$ALL" ;;
    shell | course-mfe | enrollment-mfe) emit "[\"$INPUT_APP\"]" ;;
    *)
      echo "허용되지 않는 app 값: $INPUT_APP" >&2
      exit 1
      ;;
  esac
  exit 0
fi

# push: 비교 기준(BASE)이 없거나 저장소에 없는 커밋(강제 푸시)이면 전부 배포한다.
if [ -z "$BASE" ] || [[ "$BASE" =~ ^0+$ ]] || ! git cat-file -e "${BASE}^{commit}" 2> /dev/null; then
  emit "$ALL"
  exit 0
fi

changed="$(git diff --name-only "$BASE" "$SHA" -- frontend scripts/deploy-frontend.ps1)"

if grep -Eq '^(frontend/packages/|frontend/package\.json$|frontend/package-lock\.json$|frontend/tsconfig\.base\.json$|frontend/\.prettierrc\.json$|scripts/deploy-frontend\.ps1$)' <<< "$changed"; then
  emit "$ALL"
  exit 0
fi

selected=()
for app in course-mfe enrollment-mfe shell; do
  if grep -q "^frontend/apps/${app}/" <<< "$changed"; then
    selected+=("$app")
  fi
done

result="["
if [ "${#selected[@]}" -gt 0 ]; then
  first=1
  for app in "${selected[@]}"; do
    if [ "$first" -eq 0 ]; then result+=","; fi
    result+="\"$app\""
    first=0
  done
fi
result+="]"
emit "$result"
