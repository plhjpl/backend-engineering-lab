#!/usr/bin/env bash
# 재부팅 후 실습 환경이 자동 복구됐는지 점검한다.
# 사용: ~/lab/scripts/check-health.sh
set -u
cd "$(dirname "$0")/../infra" || exit 1

ok()   { printf '  [OK]   %s\n' "$1"; }
fail() { printf '  [FAIL] %s\n' "$1"; FAILED=1; }
FAILED=0

echo "== WSL 자원"
mem=$(free -g | awk '/^Mem:/{print $2}')
echo "  메모리 ${mem}GiB / CPU $(nproc)개 / uptime: $(uptime -p)"
[ "$mem" -ge 14 ] && ok ".wslconfig memory=16GB 적용됨" || fail ".wslconfig 메모리 미적용 (현재 ${mem}GiB)"

echo "== Docker"
if docker info >/dev/null 2>&1; then ok "docker 데몬 응답 (sudo 없이)"; else fail "docker 접속 불가 (Docker Desktop 실행·WSL 연동·docker 그룹 확인)"; exit 1; fi

echo "== 실습 컨테이너"
for c in lab-postgres lab-redis; do
  s=$(docker inspect -f '{{.State.Health.Status}}' "$c" 2>/dev/null || echo "없음")
  [ "$s" = healthy ] && ok "$c healthy" || fail "$c 상태: $s"
done

echo "== 접속 테스트"
set -a; . ./.env; set +a
PGPASSWORD="$POSTGRES_PASSWORD" psql -h localhost -U labuser -d backend_lab -tAc 'select 1' >/dev/null 2>&1 \
  && ok "PostgreSQL 접속" || fail "PostgreSQL 접속 실패"
[ "$(redis-cli -h 127.0.0.1 ping 2>/dev/null)" = PONG ] && ok "Redis PONG" || fail "Redis 응답 없음"

echo "== 전체 컨테이너"
docker ps -a --format '  {{.Names}}\t{{.Status}}' | sort

echo
[ "$FAILED" -eq 0 ] && echo "결과: 정상 복구" || echo "결과: 확인 필요 항목 있음"
exit "$FAILED"
