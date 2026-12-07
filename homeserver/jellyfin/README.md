# Jellyfin 홈 미디어 서버 (NucBox_K12)

NucBox_K12(Windows 11 + WSL2 + Docker Desktop)에서 Jellyfin을 운영하는 구성.
설계서 「Jellyfin NUC 홈 미디어 서버 구축 설계서 v1.0」을 기준으로 2026-12-07에 1차 설치했다.

## 구성
```text
Galaxy S23 / PC / Smart TV
   ├─ LAN ──────────────▶ NUC :8096 ─┐
   └─ Tailscale(Tailnet) ▶ Serve HTTPS ┴▶ jellyfin 컨테이너
                                          ├─ /config, /cache  → D:\Docker\jellyfin (SSD)
                                          ├─ /media/* (읽기 전용) → MEDIA_ROOT (현재 D:\Media, 추후 M:\Media)
                                          └─ /media/nas-video (읽기 전용) → Synology \\NAS\video (SMB3, Tailscale 경유)
```

| 항목 | 값 |
|---|---|
| 호스트 | NucBox_K12, AMD Ryzen 7 H 255 / Radeon 780M |
| 이미지 | `jellyfin/jellyfin:latest` (설치 시점 12.4.0) |
| 내부 접속 | `http://<NUC-LAN-IP>:8096` |
| 외부 접속 | `https://<host>.<tailnet>.ts.net/` (Tailscale Serve, tailnet only) |
| NAS 동영상 | Docker CIFS 볼륨 `jellyfin_nas_video` → `/media/nas-video`, 라이브러리 "NAS 동영상" |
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

## NAS 동영상 연결 (2026-12-07)

Synology NAS의 `video` 공유폴더(약 2TB, 동영상 1,891개)를 Jellyfin이 **읽기 전용 SMB**로 직접 마운트한다.
NAS와 NUC는 서로 다른 LAN이라 Tailscale 주소(P2P 직결, 약 1ms·SSH 기준 176Mbps 측정)로 접속한다.

```bash
# WSL 에서 (저장소 homeserver/jellyfin)
NAS_SSH=<nas관리자>@<nas-tailscale-ip> scripts/nas-video.sh prepare  # .env 준비 + NAS 에 스크립트·비밀번호 업로드
ssh -t <nas관리자>@<nas-tailscale-ip> sudo sh jellyfin-nas/create-jellyfin-user.sh jellyfin video  # 사용자가 직접 (sudo)
scripts/nas-video.sh test      # 임시 볼륨으로 로그인·읽기·쓰기차단 확인
scripts/nas-video.sh deploy    # compose/.env 백업 → D:\Docker\jellyfin 반영 → up -d (실패 시 이전 설정 복구)
# Jellyfin 대시보드 → API 키 생성 → D:\Docker\jellyfin\.env 의 JELLYFIN_API_KEY= 에 입력
scripts/nas-video.sh library   # "NAS 동영상" 라이브러리(movies, ko/KR) 등록 + 스캔
scripts/nas-video.sh status    # 마운트·라이브러리·스캔 상태
```

| 파일 | 역할 |
|---|---|
| `docker-compose.yml` | `nas_video` CIFS 볼륨(`vers=3.0,ro`), `/media/nas-video` 마운트 |
| `.env.example` | `NAS_SSH`, `NAS_SMB_HOST/SHARE/USER/PASS`, `JELLYFIN_API_KEY` (실값은 `.env`, 커밋 금지) |
| `scripts/nas-video.sh` | prepare / test / deploy / library / status |
| `scripts/nas/create-jellyfin-user.sh` | NAS(DSM 7)에서 sudo: `jellyfin` 계정 생성·비밀번호 갱신, `video` RO 공유권한 + ACL `r-x---a-R-c--` |

운영 메모
- 비밀번호를 바꾸려면 `.env`의 `NAS_SMB_PASS`를 비우고 `prepare` → NAS sudo 스크립트 → `docker compose down && docker volume rm jellyfin_nas_video && docker compose up -d` (CIFS 옵션은 볼륨 생성 시 고정).
- NAS가 꺼져 있거나 Tailscale이 끊기면 마운트 실패로 **컨테이너가 시작되지 않는다** → 헬스체크 `jellyfin-ct`/`jellyfin-http`(매일 08:10)로 감지, NAS 복구 후 `docker start jellyfin`.
- 네트워크 공유는 실시간 감시가 안 되므로 새 파일은 예약 작업 "미디어 라이브러리 스캔"(기본 12시간)으로 반영. 바로 반영: 대시보드 → 라이브러리 → 스캔.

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
| 11 | NAS 동영상은 Docker **CIFS 볼륨**으로 컨테이너가 직접 마운트 | Windows 드라이브 매핑(Z:)은 Docker Desktop 컨테이너에서 안 보이거나 재부팅 후 끊김. WSL 마운트는 sudo·기동 순서 의존. 볼륨은 Docker가 매번 다시 마운트 | NAS 불통 시 Jellyfin 전체가 안 뜨는 단점 → 잦으면 로컬 라이브러리와 컨테이너 분리 검토 |
| 12 | NAS 전용 계정 `jellyfin` + `video` **읽기 전용**(공유권한+ACL) | 관리자 계정을 쓰지 않음. Jellyfin이 원본을 지우거나 메타데이터를 쓰지 않음(마운트도 `ro`) | — |
| 13 | SMB 주소는 Tailscale IP | NAS(다른 LAN)와 PC가 같은 서브넷이 아님. tailscale ping 결과 P2P 직결 | 같은 LAN으로 옮기면 LAN IP로 바꿔 VPN 오버헤드 제거 |
| 14 | 비밀번호는 PC에서 영숫자 24자 생성 → `.env`·NAS 600 파일로만 전달, 출력 안 함 | 대화·로그·커밋에 남기지 않음. 쉼표·`$`는 CIFS 옵션·Compose 보간을 깨뜨림 | — |
| 15 | 라이브러리 1개(movies 형식), 실시간 감시·챕터·트릭플레이 이미지 끔 | 공유폴더에 영화·드라마·다큐가 섞여 있음. 2TB를 SMB로 전부 읽는 썸네일 추출은 CPU·네트워크 부하가 큼 | 드라마를 별도 폴더로 정리하면 TV 라이브러리로 분리 |

## 남은 작업
- [ ] 관리자 PowerShell에서 `network.ps1` 실행(방화벽 규칙)
- [x] 초기 마법사 (관리자 계정) — 로컬 라이브러리 4개는 미등록
- [x] NAS `video` 공유폴더 연결 (2026-12-07)
- [ ] NAS 동영상 정리: 드라마·다큐를 별도 폴더로 → TV 라이브러리 분리
- [ ] 외장 HDD 연결 → 드라이브 문자 M: 고정 → `install.ps1 -MediaRoot M:\Media`
- [ ] Galaxy S23 LAN / Tailnet 재생 테스트, Direct Play·CPU 사용률 측정
- [ ] 백업 작업 스케줄(작업 스케줄러 또는 n8n), 백업 대상을 별도 디스크로
- [ ] n8n: `/health` 5분 체크, 디스크 용량 알림
- [ ] 안정화 후 `JELLYFIN_TAG` 고정
