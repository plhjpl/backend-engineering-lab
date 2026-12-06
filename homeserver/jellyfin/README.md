# Jellyfin 홈 미디어 서버 (NucBox_K12)

NucBox_K12(Windows 11 + WSL2 + Docker Desktop)에서 Jellyfin을 운영하는 구성.
설계서 「Jellyfin NUC 홈 미디어 서버 구축 설계서 v1.0」을 기준으로 2026-12-07에 1차 설치했다.

## 구성
```text
Galaxy S23 / PC / Smart TV
   ├─ LAN ──────────────▶ NUC :8096 ─┐
   └─ Tailscale(Tailnet) ▶ Serve HTTPS ┴▶ jellyfin 컨테이너
                                          ├─ /config, /cache  → D:\Docker\jellyfin (SSD)
                                          └─ /media/* (읽기 전용) → MEDIA_ROOT (현재 D:\Media, 추후 M:\Media)
```

| 항목 | 값 |
|---|---|
| 호스트 | NucBox_K12, AMD Ryzen 7 H 255 / Radeon 780M |
| 이미지 | `jellyfin/jellyfin:latest` (설치 시점 12.4.0) |
| 내부 접속 | `http://<NUC-LAN-IP>:8096` |
| 외부 접속 | `https://<host>.<tailnet>.ts.net/` (Tailscale Serve, tailnet only) |
| 백업 | `scripts/backup.ps1` → `D:\Docker\jellyfin\backup\<yyyyMMdd_HHmm>` |

## 설치
```powershell
# 1) 이 폴더를 D:\Docker\jellyfin 에 복사
# 2) 설치 (M:\ 가 있으면 M:\Media, 없으면 D:\Media 사용)
powershell -ExecutionPolicy Bypass -File D:\Docker\jellyfin\scripts\install.ps1
# 3) 네트워크 (관리자 PowerShell): 방화벽 LAN 규칙 + Tailscale Serve
powershell -ExecutionPolicy Bypass -File D:\Docker\jellyfin\scripts\network.ps1
# 4) 브라우저에서 http://localhost:8096 → 초기 마법사(관리자 계정, 한국어, 라이브러리 등록)
```
외장 HDD를 연결한 뒤에는 `install.ps1 -MediaRoot M:\Media` 를 다시 실행하면 `.env`가 바뀌고 컨테이너가 재생성된다.

> 스크립트는 UTF-8(BOM)으로 저장한다. Windows PowerShell 5.1은 BOM 없는 UTF-8 한글을 CP949로 읽어 깨뜨린다.

## 결정 기록 (ADR 요약)

| # | 결정 | 이유 | 대안 / 재검토 조건 |
|---|---|---|---|
| 1 | Docker Desktop 위 Linux 컨테이너, **GPU 전달 없이** CPU/Direct Play로 시작 | Windows+WSL2+Docker Desktop에서 AMD GPU를 컨테이너 VA-API로 쓰는 것은 공식 지원 경로가 아님. 이미 n8n·Immich 등이 같은 Docker Desktop에서 돌고 있어 운영 방식 통일 | 트랜스코딩 병목이 측정되면 Windows 네이티브 Jellyfin(AMF) 또는 Ubuntu 네이티브(VA-API) |
| 2 | 미디어 경로를 `.env`의 `MEDIA_ROOT` 변수로 분리 | 설치 시점에 외장 HDD(M:)가 연결되어 있지 않음. Compose 수정 없이 D:→M: 전환 가능 | HDD 연결 후 `M:/Media` 로 변경 |
| 3 | 미디어는 `read_only` 바인드 | Jellyfin이 원본을 수정·삭제하지 않도록. Immich 저장소와도 분리 | 메타데이터를 원본 폴더에 저장하려면 해제 필요(권장하지 않음) |
| 4 | config/cache는 SSD(D:) | DB·메타데이터·트랜스코딩 임시 파일은 랜덤 I/O가 많음 | — |
| 5 | 외부 접속은 Tailscale **Serve**(Funnel 아님), 공유기 포트포워딩 없음 | 인터넷에 노출하지 않고 Tailnet 기기만 HTTPS로 접속. 이미 Tailscale이 설치·로그인되어 있었음 | 가족 외 사용자 공유가 필요하면 Tailnet 공유 또는 리버스 프록시+인증 재검토 |
| 6 | 방화벽은 Private 프로필 + LocalSubnet 만 허용 | LAN 밖에서 8096 직접 접근 차단 | — |
| 7 | 이미지 `latest`로 설치, 안정화 후 태그 고정 | 설계서 권장. 설치 버전 12.4.0 기록 | 업데이트 전 `backup.ps1` 실행 후 `JELLYFIN_TAG` 변경 |
| 8 | Compose에 healthcheck 추가 | `docker ps`/n8n에서 상태를 바로 확인 | — |
| 9 | 백업은 컨테이너 정지 후 robocopy, `finally`에서 재기동 | SQLite DB를 실행 중 복사하면 깨질 수 있음. 백업 실패해도 서비스는 다시 올라와야 함 | 별도 백업 디스크 확보 시 `-Dest` 변경 |
| 10 | 스크립트는 UTF-8(BOM)으로 저장 | Windows PowerShell 5.1 한글 깨짐 방지 | PowerShell 7 사용 시 불필요 |

## 남은 작업
- [ ] 관리자 PowerShell에서 `network.ps1` 실행(방화벽 규칙)
- [ ] 초기 마법사: 관리자·가족 계정, 한국어/대한민국, 라이브러리 4개 등록
- [ ] 외장 HDD 연결 → 드라이브 문자 M: 고정 → `install.ps1 -MediaRoot M:\Media`
- [ ] Galaxy S23 LAN / Tailnet 재생 테스트, Direct Play·CPU 사용률 측정
- [ ] 백업 작업 스케줄(작업 스케줄러 또는 n8n), 백업 대상을 별도 디스크로
- [ ] n8n: `/health` 5분 체크, 디스크 용량 알림
- [ ] 안정화 후 `JELLYFIN_TAG` 고정
