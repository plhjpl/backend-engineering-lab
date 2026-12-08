#!/usr/bin/env bash
# Synology NAS 동영상(video 공유폴더)을 Jellyfin 에 연결 — NucBox_K12 WSL 에서 실행.
#
#   nas-video.sh prepare   .env 에 NAS SMB 접속값 준비(비밀번호 생성), NAS 에 계정 생성 스크립트·비밀번호 업로드
#                          → 출력된 sudo 명령을 사용자가 별도 터미널에서 실행 (NAS 관리자 비밀번호 필요)
#   nas-video.sh sync      NAS 에서 하드링크 트리(.jellyfin/movies|tv|musicvideos) 갱신 → 바뀌었으면 Jellyfin 스캔
#                          (원본은 그대로. 매일 작업 스케줄러 JellyfinNasTreeSync 가 실행)
#   nas-video.sh test      임시 Docker CIFS 볼륨으로 SMB 로그인·읽기 확인 (Jellyfin 은 건드리지 않음)
#   nas-video.sh deploy    저장소 파일을 D:\Docker\jellyfin 에 반영(백업 후) → docker compose up -d → 마운트 확인
#   nas-video.sh library   Jellyfin API 로 NAS 영화/TV/뮤직비디오 라이브러리 등록 + 스캔 (JELLYFIN_API_KEY 필요)
#   nas-video.sh status    마운트·라이브러리·스캔 상태 요약
#
# 비밀번호·API 키는 .env(커밋 제외)에만 두고 출력하지 않는다.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
SRC=$(cd "$HERE/.." && pwd)                       # 저장소 homeserver/jellyfin
DEPLOY=${DEPLOY:-/mnt/d/Docker/jellyfin}          # 실제 운영 폴더 (D:\Docker\jellyfin)
DEPLOY_WIN=${DEPLOY_WIN:-'D:\Docker\jellyfin'}
ENVF="$DEPLOY/.env"
DOCKER_WIN=${DOCKER_WIN:-docker.exe}               # compose 는 Windows docker 로 (기존 프로젝트 경로 D:\ 유지)
NAS_MNT=/media/nas                                # 컨테이너 안 마운트 지점 (= NAS video/.jellyfin)
# 라이브러리: 이름|collectionType|컨테이너 경로
LIBS=("NAS 영화|movies|$NAS_MNT/movies" "NAS TV|tvshows|$NAS_MNT/tv" "NAS 뮤직비디오|musicvideos|$NAS_MNT/musicvideos"
      "NAS 음악|music|/media/nas-music"
      "arr 영화|movies|/media/arr/movies" "arr TV|tvshows|/media/arr/tv")
LEGACY_LIBS=("NAS 동영상")                         # 하드링크 트리 이전의 통합 라이브러리 → library 실행 시 삭제
SYNC_LOG="$DEPLOY/logs/nas-tree-sync.log"
SSH_OPTS=(-o BatchMode=yes -o ConnectTimeout=10 -o LogLevel=ERROR)

die() { echo "ERROR: $*" >&2; exit 1; }
env_get() { grep -E "^$1=" "$ENVF" 2>/dev/null | tail -n1 | cut -d= -f2- | tr -d '\r' || true; }
env_set() {  # 기존 줄을 지우고 CRLF 로 추가 (.env 는 UTF-8 BOM + CRLF)
  local k=$1 v=$2 tmp
  tmp=$(mktemp)
  grep -vE "^$k=" "$ENVF" > "$tmp" || true
  printf '%s=%s\r\n' "$k" "$v" >> "$tmp"
  cat "$tmp" > "$ENVF"; rm -f "$tmp"
}
need_env() { local v; v=$(env_get "$1"); [ -n "$v" ] || die ".env 에 $1 이 없습니다 (먼저 prepare)"; printf '%s' "$v"; }
nas_ssh() { ssh "${SSH_OPTS[@]}" "$(need_env NAS_SSH)" "$@"; }
jf_api() {  # jf_api METHOD PATH [JSON]  — 컨테이너 안에서 호출 (호스트→8096 일부 API 타임아웃 이력)
  local key; key=$(need_env JELLYFIN_API_KEY)
  if [ -n "${3:-}" ]; then
    docker exec -i -e "K=$key" jellyfin sh -c \
      'curl -fsS -X "$0" -H "Authorization: MediaBrowser Token=\"$K\"" -H "Content-Type: application/json" --data-binary @- "http://localhost:8096$1"' \
      "$1" "$2" <<< "$3"
  else
    docker exec -e "K=$key" jellyfin sh -c \
      'curl -fsS -X "$0" -H "Authorization: MediaBrowser Token=\"$K\"" "http://localhost:8096$1"' "$1" "$2"
  fi
}
urlenc() { python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1]))' "$1"; }

cmd_prepare() {
  [ -f "$ENVF" ] || die "$ENVF 없음"
  [ -n "$(env_get NAS_SSH)" ]      || env_set NAS_SSH "${NAS_SSH:?NAS_SSH=user@host 를 지정해 실행 (처음 1회)}"
  [ -n "$(env_get NAS_SMB_HOST)" ] || env_set NAS_SMB_HOST "${NAS_SMB_HOST:-$(env_get NAS_SSH | cut -d@ -f2)}"
  [ -n "$(env_get NAS_SMB_SHARE)" ] || env_set NAS_SMB_SHARE video
  [ -n "$(env_get NAS_SMB_USER)" ] || env_set NAS_SMB_USER jellyfin
  if [ -z "$(env_get NAS_SMB_PASS)" ]; then
    # 영숫자 24자: CIFS 옵션(쉼표)·Compose 보간($)을 깨지 않는 문자만
    env_set NAS_SMB_PASS "$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24)"
    echo "NAS_SMB_PASS 생성 → .env (출력하지 않음)"
  fi
  grep -q '^JELLYFIN_API_KEY=' "$ENVF" || env_set JELLYFIN_API_KEY ""

  nas_ssh 'mkdir -p ~/jellyfin-nas && chmod 700 ~/jellyfin-nas'
  nas_ssh 'cat > ~/jellyfin-nas/create-jellyfin-user.sh' < "$HERE/nas/create-jellyfin-user.sh"
  env_get NAS_SMB_PASS | nas_ssh 'umask 077; cat > ~/.jellyfin_smb_pw'
  echo
  echo "▶ 별도 터미널(WSL)에서 아래 명령을 실행하고, NAS 관리자($(env_get NAS_SSH | cut -d@ -f1)) 비밀번호를 입력하세요:"
  echo "   ssh -t $(env_get NAS_SSH) sudo sh jellyfin-nas/create-jellyfin-user.sh $(env_get NAS_SMB_USER) $(env_get NAS_SMB_SHARE)"
  echo "  끝나면: $0 test"
}

cmd_test() {
  local host share user vol=jellyfin_nas_test mshare
  host=$(need_env NAS_SMB_HOST); share=$(need_env NAS_SMB_SHARE); user=$(need_env NAS_SMB_USER)
  docker volume rm -f "$vol" >/dev/null 2>&1 || true
  docker volume create -d local -o type=cifs -o "device=//$host/$share/.jellyfin" \
    -o "o=username=$user,password=$(need_env NAS_SMB_PASS),vers=3.0,ro,iocharset=utf8,noserverino" "$vol" >/dev/null
  trap 'docker volume rm -f '"$vol"' >/dev/null 2>&1 || true' RETURN
  echo "SMB //$host/$share/.jellyfin (user=$user) 마운트 테스트..."
  docker run --rm -v "$vol:/m:ro" busybox sh -c '
    for d in movies tv musicvideos; do echo "  $d: $(ls -A /m/$d 2>/dev/null | wc -l) 항목"; done
    touch /m/.w 2>/dev/null && { rm -f /m/.w; echo "  경고: 쓰기 가능"; } || echo "  쓰기 차단 확인(ro)"
    ls /m | head -3 | sed "s/^/  예: /"' || die "마운트 실패 — 계정 생성 여부·비밀번호·SMB 서비스 확인 (docker 오류 메시지 참고)"
  mshare=$(env_get NAS_MUSIC_SHARE); mshare=${mshare:-music}
  docker volume rm -f "$vol" >/dev/null 2>&1 || true
  docker volume create -d local -o type=cifs -o "device=//$host/$mshare" \
    -o "o=username=$user,password=$(need_env NAS_SMB_PASS),vers=3.0,ro,iocharset=utf8,noserverino" "$vol" >/dev/null
  echo "SMB //$host/$mshare 마운트 테스트..."
  docker run --rm -v "$vol:/m:ro" busybox sh -c '
    echo "  최상위 항목: $(ls -A /m | wc -l), 음악 파일: $(find /m -type f \( -iname "*.mp3" -o -iname "*.flac" -o -iname "*.m4a" \) | wc -l)"
    touch /m/.w 2>/dev/null && { rm -f /m/.w; echo "  경고: 쓰기 가능"; } || echo "  쓰기 차단 확인(ro)"' \
    || die "음악 공유폴더 마운트 실패 — create-jellyfin-user.sh jellyfin $mshare 실행 여부 확인"
}

cmd_deploy() {
  local ts bak
  ts=$(date +%Y%m%d_%H%M%S); bak="$DEPLOY/backup/compose_$ts"
  mkdir -p "$bak"
  cp "$DEPLOY/docker-compose.yml" "$bak/"; cp "$ENVF" "$bak/.env"
  echo "이전 compose/.env 백업: $bak"
  cp "$SRC/docker-compose.yml" "$SRC/.env.example" "$DEPLOY/"
  mkdir -p "$DEPLOY/scripts/nas" "$DEPLOY/radio"
  cp "$SRC/radio/radio_proxy.py" "$SRC/radio/stations.json" "$DEPLOY/radio/"
  cp "$SRC/scripts/nas-video.sh" "$SRC/scripts/register-sync-task.ps1" "$DEPLOY/scripts/"
  cp "$SRC/scripts/nas/create-jellyfin-user.sh" "$SRC/scripts/nas/jellyfin-tree.py" "$DEPLOY/scripts/nas/"
  ( cd /mnt/c && "$DOCKER_WIN" compose --project-directory "$DEPLOY_WIN" config --quiet ) || die "compose 설정 오류"
  ( cd /mnt/c && "$DOCKER_WIN" compose --project-directory "$DEPLOY_WIN" up -d ) \
    || { echo "up 실패 → 이전 설정으로 복구"; cp "$bak/docker-compose.yml" "$DEPLOY/";
         ( cd /mnt/c && "$DOCKER_WIN" compose --project-directory "$DEPLOY_WIN" up -d ); die "deploy 실패 (복구함)"; }
  for _ in $(seq 1 24); do
    [ "$(docker inspect -f '{{.State.Health.Status}}' jellyfin 2>/dev/null)" = healthy ] && break; sleep 5
  done
  echo "컨테이너: $(docker inspect -f '{{.State.Status}}/{{.State.Health.Status}}' jellyfin)"
  docker exec jellyfin sh -c "for d in movies tv musicvideos; do echo \"$NAS_MNT/\$d: \$(ls -A $NAS_MNT/\$d | wc -l) 항목\"; done; echo \"/media/nas-music: \$(ls -A /media/nas-music | wc -l) 항목\""
}

lib_exists() { jf_api GET /Library/VirtualFolders | python3 -c 'import sys,json; sys.exit(0 if any(f["Name"]==sys.argv[1] for f in json.load(sys.stdin)) else 1)' "$1"; }

cmd_library() {
  local spec name ctype path
  for name in "${LEGACY_LIBS[@]}"; do               # 라이브러리 정의만 지운다 (NAS 파일과 무관)
    if lib_exists "$name"; then
      jf_api DELETE "/Library/VirtualFolders?name=$(urlenc "$name")&refreshLibrary=false" >/dev/null
      echo "이전 라이브러리 '$name' 삭제"
    fi
  done
  for spec in "${LIBS[@]}"; do
    IFS='|' read -r name ctype path <<< "$spec"
    if lib_exists "$name"; then echo "라이브러리 '$name' 이미 있음"; continue; fi
    # 실시간 감시는 네트워크 공유에서 동작하지 않아 끄고 sync 후 스캔·예약 스캔에 맡김.
    # 챕터 이미지·트릭플레이(미리보기 썸네일)는 2TB 를 SMB 로 전부 읽고 CPU 를 오래 쓰므로 끔.
    jf_api POST "/Library/VirtualFolders?name=$(urlenc "$name")&collectionType=$ctype&refreshLibrary=false" "$(cat <<JSON
{"LibraryOptions":{
  "PathInfos":[{"Path":"$path"}],
  "PreferredMetadataLanguage":"ko","MetadataCountryCode":"KR",
  "EnableRealtimeMonitor":false,
  "EnableChapterImageExtraction":false,"ExtractChapterImagesDuringLibraryScan":false,
  "EnableTrickplayImageExtraction":false,"ExtractTrickplayImagesDuringLibraryScan":false,
  "SaveLocalMetadata":false,"EnableEmbeddedTitles":false,
  "AutomaticRefreshIntervalDays":0
}}
JSON
)" >/dev/null
    echo "라이브러리 '$name' 등록 ($path, $ctype, ko/KR)"
  done
  jf_api POST /Library/Refresh >/dev/null && echo "전체 라이브러리 스캔 시작"
}

cmd_sync() {
  local share root out
  share=$(need_env NAS_SMB_SHARE); root=${NAS_SHARE_PATH:-/volume1/$share}
  mkdir -p "$(dirname "$SYNC_LOG")"
  nas_ssh 'mkdir -p ~/jellyfin-nas && chmod 700 ~/jellyfin-nas && cat > ~/jellyfin-nas/jellyfin-tree.py' < "$HERE/nas/jellyfin-tree.py"
  if ! out=$(nas_ssh "python3 -I ~/jellyfin-nas/jellyfin-tree.py --root '$root' --apply" 2>&1); then
    echo "$(date '+%F %T') FAIL $(echo "$out" | tail -n1)" >> "$SYNC_LOG"; die "트리 갱신 실패: $out"
  fi
  echo "$out"
  echo "$(date '+%F %T') OK $(echo "$out" | tr '\n' ' ')" >> "$SYNC_LOG"
  if echo "$out" | tail -n1 | grep -qE '(new|removed|relink) [1-9]'; then
    if [ -n "$(env_get JELLYFIN_API_KEY)" ] && jf_api POST /Library/Refresh >/dev/null; then echo "변경 있음 → Jellyfin 스캔 시작"; fi
  fi
}

cmd_status() {
  echo "컨테이너: $(docker inspect -f '{{.State.Status}}/{{.State.Health.Status}}' jellyfin 2>/dev/null || echo 없음)"
  echo "마운트 $NAS_MNT: $(docker exec jellyfin sh -c "for d in movies tv musicvideos; do printf '%s %s  ' \$d \$(ls -A $NAS_MNT/\$d 2>/dev/null | wc -l); done")"
  echo "마운트 /media/nas-music: $(docker exec jellyfin sh -c 'ls -A /media/nas-music 2>/dev/null | wc -l') 항목"
  [ -f "$SYNC_LOG" ] && echo "마지막 sync: $(tail -n1 "$SYNC_LOG")"
  [ -n "$(env_get JELLYFIN_API_KEY)" ] || { echo "(JELLYFIN_API_KEY 없음 — 라이브러리 상태 생략)"; return; }
  jf_api GET /Library/VirtualFolders | python3 -c '
import sys,json
for f in json.load(sys.stdin):
    print("라이브러리: %s %s %s 진행:%s 상태:%s" % (f["Name"], f.get("CollectionType"), f.get("Locations"), f.get("RefreshProgress"), f.get("RefreshStatus")))'
  jf_api GET /Items/Counts | python3 -c '
import sys,json
c=json.load(sys.stdin)
print("항목 수: 영화 %s, 시리즈 %s, 에피소드 %s, 뮤직비디오 %s, 앨범 %s, 곡 %s" % (c["MovieCount"], c["SeriesCount"], c["EpisodeCount"], c.get("MusicVideoCount"), c.get("AlbumCount"), c.get("SongCount")))'
  jf_api GET /ScheduledTasks | python3 -c '
import sys,json
for t in json.load(sys.stdin):
    if t.get("Key") == "RefreshLibrary":
        r = t.get("LastExecutionResult") or {}
        print("스캔 작업: %s %s 마지막 %s %s" % (t["State"], t.get("CurrentProgressPercentage") or "", r.get("Status", "-"), r.get("EndTimeUtc", "")[:19]))'
}

case "${1:-}" in
  prepare) cmd_prepare ;; sync) cmd_sync ;; test) cmd_test ;; deploy) cmd_deploy ;; library) cmd_library ;; status) cmd_status ;;
  *) sed -n '2,14p' "$0"; exit 2 ;;
esac
