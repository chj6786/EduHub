#!/usr/bin/env bash
# EduHub frontend deploy script (MFE-06), bash version for macOS/Linux.
# Usage: deploy-frontend.sh <shell|course-mfe|enrollment-mfe> [source-dir] [--rollback]
# Env: WEB_ROOT (default: <repo>/run/web)
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/.." && pwd)"
app=""
source_dir=""
rollback=0
for a in "$@"; do
  case "$a" in
    --rollback) rollback=1 ;;
    *)
      if [ -z "$app" ]; then
        app="$a"
      elif [ -z "$source_dir" ]; then
        source_dir="$a"
      else
        echo "too many arguments" >&2
        exit 2
      fi
      ;;
  esac
done
web_root="${WEB_ROOT:-$repo_root/run/web}"

case "$app" in
  shell) dest="$web_root/shell"; entry="index.html" ;;
  course-mfe) dest="$web_root/mfe/course"; entry="remoteEntry.js" ;;
  enrollment-mfe) dest="$web_root/mfe/enrollment"; entry="remoteEntry.js" ;;
  *) echo "Usage: $0 <shell|course-mfe|enrollment-mfe> [source-dir] [--rollback]" >&2; exit 2 ;;
esac
[ -n "$source_dir" ] || source_dir="$repo_root/frontend/apps/$app/dist"
new="$dest.new"
prev="$dest.prev"
broken="$dest.broken"
history_log="$web_root/deploy-history.log"
action=deploy
if [ "$rollback" -eq 1 ]; then action=rollback; fi

log() {
  mkdir -p "$web_root"
  local line
  line="$(date '+%Y-%m-%d %H:%M:%S')"$'\t'"$action"$'\t'"$app"$'\t'"$1"
  echo "$line" >> "$history_log"
  echo "$line"
}
failed=0
fail() {
  failed=1
  log "fail:$1" >/dev/null || true
  echo "ERROR: $1" >&2
  exit 1
}
# Any unexpected command failure (cp, mv, mkdir ...) is also recorded in the history.
trap 'rc=$?; if [ "$failed" -eq 0 ]; then failed=1; log "fail:command failed (exit $rc) at line $LINENO" >/dev/null || true; fi' ERR

if [ "$rollback" -eq 1 ]; then
  [ -d "$prev" ] || fail "no previous version for $app"
  rm -rf "$broken"
  if [ -d "$dest" ]; then mv "$dest" "$broken"; fi
  if ! mv "$prev" "$dest"; then
    msg="rename of previous version failed"
    if [ -d "$broken" ] && ! mv "$broken" "$dest"; then msg="$msg (restore also failed)"; fi
    fail "$msg"
  fi
  echo "Rolled back: $app (bad version kept in $broken)"
else
  [ -f "$source_dir/$entry" ] || fail "$entry not found in $source_dir; run npm run build:deploy first"
  mkdir -p "$(dirname "$dest")"
  rm -rf "$new"
  mkdir -p "$new"
  cp -R "$source_dir"/. "$new"/
  rm -rf "$prev"
  had_dest=0
  if [ -d "$dest" ]; then had_dest=1; mv "$dest" "$prev"; fi
  if ! mv "$new" "$dest"; then
    msg="rename failed"
    if [ "$had_dest" -eq 1 ] && ! mv "$prev" "$dest"; then msg="$msg (restore also failed)"; fi
    fail "$msg"
  fi
  echo "Deployed: $app -> $dest"
fi
log ok >/dev/null
