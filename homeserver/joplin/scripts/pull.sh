#!/usr/bin/env bash
# Joplin Server DB 덤프 NAS 밖 사본: NAS /volume1/docker/joplin/backup → D:\Backup\joplin (미니PC)
# NAS의 joplin-backup 사이드카가 매일 03시 이후 pg_dump. 여기서는 05:10에 가져와 30일 보관.
# 덤프가 26시간 넘게 갱신 안 됐거나 가져오기 실패 시 카톡 알림. 상태: D:\Backup\joplin-backup-status.log
# 실행: Windows 작업 "Joplin Backup Pull"(매일 05:10) → wsl 이 스크립트. 원본: ~/lab/homeserver/joplin/scripts/pull.sh
set -euo pipefail
NAS_HOST="${NAS_HOST:?NAS_HOST=user@nas-tailscale-ip 지정}"
SRC="/volume1/docker/joplin/backup/"
DST="${DST:-/mnt/d/Backup/joplin}"
KEEP="${KEEP:-30}"
LOG="$HOME/joplin-backup/pull.log"
STATUS_LOG=/mnt/d/Backup/joplin-backup-status.log
SSH_OPTS="-o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR"
PS_EXE=/mnt/c/Windows/System32/WindowsPowerShell/v1.0/powershell.exe
ALERT_PS='%USERPROFILE%\kakao-notify\send_alert.ps1'
STEP="준비"
log()   { echo "$(date '+%F %T') $*" >> "$LOG"; }
alert() { "$PS_EXE" -NoProfile -ExecutionPolicy Bypass -File "$ALERT_PS" -Text "[$(hostname)] $1" >/dev/null 2>&1 && log "카톡 알림 전송" || log "카톡 알림 실패"; }
on_exit() {
  rc=$?
  if [ $rc -ne 0 ]; then
    log "FAIL step=$STEP rc=$rc"
    echo "$(date '+%F %T') Joplin 백업 실패 ($STEP)" >> "$STATUS_LOG"
    alert "Joplin 서버 백업 실패 (단계: $STEP). NAS joplin-backup 컨테이너·Tailscale 확인. 로그: ~/joplin-backup/pull.log"
  fi
}
trap on_exit EXIT
mkdir -p "$DST"

STEP="rsync"
rsync -a --include='joplin-*.dump' --include='last-ok' --exclude='*' -e "ssh $SSH_OPTS" "$NAS_HOST:$SRC" "$DST/"

STEP="신선도"
last=$(date -d "$(cat "$DST/last-ok")" +%s)
age_h=$(( ($(date +%s) - last) / 3600 ))
[ "$age_h" -le 26 ] || { log "덤프가 ${age_h}시간 전"; exit 3; }
newest=$(ls -1t "$DST"/joplin-*.dump | head -1)
[ -s "$newest" ] || exit 4

STEP="정리"
find "$DST" -name 'joplin-*.dump' -mtime +"$KEEP" -delete
log "ok $(basename "$newest") $(du -h "$newest" | cut -f1) age=${age_h}h"
echo "$(date '+%F %T') Joplin 백업 정상 $(basename "$newest")" >> "$STATUS_LOG"
