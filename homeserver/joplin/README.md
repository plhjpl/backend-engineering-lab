# Joplin Server (Synology NAS)

메모 수집함 역할. Joplin 클라이언트(미니PC·노트북·갤럭시)가 tailnet으로 동기화하고, 정리할 메모만 나중에 Obsidian LLM wiki로 옮긴다(단방향, 4단계 예정).

## 구성
| 항목 | 값 |
|---|---|
| 위치 | NAS `/volume1/docker/joplin` (Container Manager, compose project `joplin`) |
| 컨테이너 | `joplin-server`(joplin/server:3.7.6), `joplin-db`(postgres:16-alpine, named volume `joplin_joplin_pgdata`), `joplin-backup`(pg_dump 사이드카) |
| 접속 | `https://<nas>.<tailnet>.ts.net:22300` (NAS `tailscale serve --https=22300` → `127.0.0.1:22301`, tailnet 전용) |
| 비밀값 | NAS `.env`(root 600, setup 시 자동 생성). 관리자·동기화 계정, E2EE 마스터 비밀번호는 Vaultwarden |

- `APP_BASE_URL`과 요청 Host가 다르면 서버가 `Invalid origin`으로 거부한다. 로컬 확인 시 `-H "Host: <dnsname>:22300"` 필요(`setup-nas.sh`의 `ping`).
- DB는 NAS 로컬 디스크에 둔다. DB를 SMB/CIFS 위에 두는 구성은 금지(손상 위험).
- 첫 HTTPS 접속은 인증서 발급 때문에 수십 초 걸릴 수 있다.

## 운영
```sh
sudo sh /volume1/docker/joplin/scripts/setup-nas.sh up|serve|status|down   # NAS (sudo 필요)
```
업그레이드: compose의 이미지 태그 변경 → NAS에 복사 → `setup-nas.sh up`.

## 백업
- NAS `joplin-backup`: 매일 03시 이후 `pg_dump -Fc` → `backup/joplin-YYYYMMDD.dump` 14일 보관, `last-ok`. 소유자 NAS 사용자:users 640(미니PC rsync용).
- 미니PC: `scripts/pull.sh`(설치 위치 `~/joplin-backup/pull.sh`, `NAS_HOST` 지정), Windows 작업 `Joplin Backup Pull` 05:10 → `D:\Backup\joplin` 30일. 덤프가 26시간 넘게 갱신 안 됐거나 실패하면 카톡.
- 헬스체크 행: `joplin-http`, `t-joplin-pull`, `joplin-pull`, `joplin-pull-fail`.
- Hyper Backup: 보류(2026-12-09).

복원:
```sh
docker exec -i joplin-db pg_restore -U joplin -d joplin --clean --if-exists < joplin-YYYYMMDD.dump
```
