#!/bin/sh
# NAS에서 실행: sudo sh /volume1/docker/joplin/scripts/setup-nas.sh [up|serve|status|down]
set -eu
DIR=/volume1/docker/joplin
TS=/var/packages/Tailscale/target/bin/tailscale
PORT_HTTPS=22300
PORT_LOCAL=22301
cd "$DIR"

ping() { curl -fsS -m5 -H "Host: $(nas_dns):$PORT_HTTPS" "http://127.0.0.1:$PORT_LOCAL/api/ping"; }

dc() { if docker compose version >/dev/null 2>&1; then docker compose "$@"; else docker-compose "$@"; fi; }

nas_dns() { $TS status --json | python3 -c 'import sys,json;print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))'; }

ensure_env() {
  if [ ! -f .env ]; then
    PW=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 32)
    {
      echo "POSTGRES_USER=joplin"
      echo "POSTGRES_DATABASE=joplin"
      echo "POSTGRES_PASSWORD=$PW"
      echo "APP_BASE_URL=https://$(nas_dns):$PORT_HTTPS"
    } > .env
    chmod 600 .env
    echo "[env] .env 생성 (비밀번호는 파일에만 저장)"
  fi
  grep APP_BASE_URL .env
}

case "${1:-up}" in
  up)
    ensure_env
    dc pull
    dc up -d
    echo "[up] 서버 기동 대기..."
    i=0
    until ping >/dev/null 2>&1; do
      i=$((i+1)); [ $i -gt 60 ] && { echo "[up] 60회 대기 실패"; dc logs --tail 50 app; exit 1; }
      sleep 5
    done
    ping; echo
    "$0" serve
    ;;
  serve)
    $TS serve --bg --https=$PORT_HTTPS http://127.0.0.1:$PORT_LOCAL
    $TS serve status
    ;;
  status)
    dc ps; $TS serve status; ping; echo
    ;;
  down)
    $TS serve --https=$PORT_HTTPS off || true
    dc down
    ;;
  *) echo "usage: $0 [up|serve|status|down]"; exit 2;;
esac
