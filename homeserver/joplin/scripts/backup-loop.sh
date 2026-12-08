#!/bin/sh
# joplin-backup 사이드카(postgres:16-alpine)에서 실행. 매일 BACKUP_HOUR 이후 하루 1회 pg_dump.
# 결과: /backup/joplin-YYYYMMDD.dump (KEEP_DAYS일 보관), /backup/last-ok
set -u
HOUR=${BACKUP_HOUR:-3}
KEEP=${KEEP_DAYS:-14}
export PGPASSWORD="$POSTGRES_PASSWORD"
OWNER=${BACKUP_OWNER:-1026:100}   # NAS 사용자 uid:users -> 미니PC가 ssh/rsync로 가져갈 수 있게
fixperm() { chown "$OWNER" /backup/joplin-*.dump /backup/last-* 2>/dev/null; chmod 640 /backup/joplin-*.dump 2>/dev/null; }
fixperm
while :; do
  D=$(date +%Y%m%d); H=$(date +%H)
  F=/backup/joplin-$D.dump
  if [ ! -s "$F" ] && [ "${H#0}" -ge "$HOUR" ]; then
    if pg_dump -h db -U "$POSTGRES_USER" -d "$POSTGRES_DATABASE" -Fc -f "$F.partial" && [ -s "$F.partial" ]; then
      mv "$F.partial" "$F"; chmod 640 "$F"
      find /backup -name 'joplin-*.dump' -mtime +"$KEEP" -delete
      date '+%F %T' > /backup/last-ok
      fixperm
      echo "$(date '+%F %T') ok $F $(du -h "$F" | cut -f1)"
    else
      rm -f "$F.partial"; echo "$(date '+%F %T') FAIL pg_dump"
      date '+%F %T' > /backup/last-fail
    fi
  fi
  sleep 1800
done
