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
                                          └─ /media/nas/{movies,tv,musicvideos} (읽기 전용)
                                               → Synology \\NAS\video\.jellyfin (하드링크 트리, SMB3, Tailscale 경유)
                                          └─ /media/nas-music (읽기 전용) → Synology \\NAS\music (원본 그대로)
```

| 항목 | 값 |
|---|---|
| 호스트 | NucBox_K12, AMD Ryzen 7 H 255 / Radeon 780M |
| 이미지 | `jellyfin/jellyfin:latest` (설치 시점 12.4.0) |
| 내부 접속 | `http://<NUC-LAN-IP>:8096` |
| 외부 접속 | `https://<host>.<tailnet>.ts.net/` (Tailscale Serve, tailnet only) |
| NAS 동영상 | Docker CIFS 볼륨 `jellyfin_nas_jellyfin` → `/media/nas`, 라이브러리 "NAS 영화"·"NAS TV"·"NAS 뮤직비디오" / 볼륨 `jellyfin_nas_music` → `/media/nas-music`, 라이브러리 "NAS 음악" |
| 라디오 | 컨테이너 `radio-proxy`(같은 Compose) → Live TV 튜너 "한국 라디오" 150채널, 자동 주소 갱신 — [radio/README.md](radio/README.md) |
| 팟캐스트 | 별도 서비스 Audiobookshelf — [../audiobookshelf](../audiobookshelf/README.md) |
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
공유폴더 맨 위에 영화·방송 회차·뮤비가 섞여 있어, 원본은 그대로 두고 같은 공유폴더의 숨김 폴더 `.jellyfin/`에
**하드링크 트리**(`movies/`, `tv/<쇼>/…`, `musicvideos/`)를 만들어 그 트리만 마운트한다 (용량 증가 없음, Plex 등 영향 없음).
NAS와 NUC는 서로 다른 LAN이라 Tailscale 주소(P2P 직결, 약 1ms·SSH 기준 176Mbps 측정)로 접속한다.

```bash
# WSL 에서 (저장소 homeserver/jellyfin)
NAS_SSH=<nas관리자>@<nas-tailscale-ip> scripts/nas-video.sh prepare  # .env 준비 + NAS 에 스크립트·비밀번호 업로드
ssh -t <nas관리자>@<nas-tailscale-ip> sudo sh jellyfin-nas/create-jellyfin-user.sh jellyfin video  # 사용자가 직접 (sudo)
scripts/nas-video.sh test      # 임시 볼륨으로 로그인·읽기·쓰기차단 확인
scripts/nas-video.sh sync      # NAS 에서 하드링크 트리 생성·갱신 (jellyfin-tree.py --apply), 변경 시 스캔
scripts/nas-video.sh deploy    # compose/.env 백업 → D:\Docker\jellyfin 반영 → up -d (실패 시 이전 설정 복구)
# Jellyfin 대시보드 → API 키 생성 → D:\Docker\jellyfin\.env 의 JELLYFIN_API_KEY= 에 입력
scripts/nas-video.sh library   # NAS 영화(movies)/NAS TV(tvshows)/NAS 뮤직비디오 등록(ko/KR) + 스캔, 옛 "NAS 동영상" 삭제
# 매일 05:30 sync: powershell -ExecutionPolicy Bypass -File D:\Docker\jellyfin\scripts\register-sync-task.ps1
scripts/nas-video.sh status    # 마운트·라이브러리·스캔 상태
```

### 부팅 시 NAS 마운트 실패 → 자동 기동 (2026-12-07)

재부팅 때 Docker 가 Tailscale 연결보다 먼저 뜨면 CIFS 마운트가 `operation now in progress`(연결 시간 초과)로 실패하고
컨테이너가 `Exited (255)` 로 남는다. `unless-stopped` 는 마운트 실패를 재시도하지 않아 그대로 꺼져 있고,
Tailscale Serve(`https://<호스트>.ts.net:8443` → `127.0.0.1:8096`)가 **HTTP 502** 를 낸다.

`scripts/jf_watch.py` 를 WSL `~/nucbox-health/` 에 두고, 10분마다 도는 Windows 작업 `DC Remote Watchdog`
(`dc_watch.py`)의 끝에서 호출한다.
- 꺼진 원인이 마운트 오류(`State.Error`) 또는 비정상 종료(ExitCode ≠ 0·143)일 때만 `docker start` — 직접 `docker stop` 한 경우는 그대로 둔다.
- NAS SMB(445) 가 안 닿으면 기다리고, 30분 넘게 못 띄우면 카톡 1회. 자동 기동 성공 시 카톡 1회.
- 로그 `~/nucbox-health/jf-watch.log`, 헬스체크 행 `jf-autostart-fail`.

```bash
python3 -I ~/nucbox-health/jf_watch.py --dry-run           # 판정만 (기동·카톡 없음)
docker inspect jellyfin --format '{{json .State}}'         # Error 에 mount 실패 메시지가 있는지
tail ~/nucbox-health/jf-watch.log
```

| 파일 | 역할 |
|---|---|
| `docker-compose.yml` | `nas_jellyfin` CIFS 볼륨(`//NAS/video/.jellyfin`, `vers=3.0,ro`) → `/media/nas` |
| `.env.example` | `NAS_SSH`, `NAS_SMB_HOST/SHARE/USER/PASS`, `JELLYFIN_API_KEY` (실값은 `.env`, 커밋 금지) |
| `scripts/nas-video.sh` | prepare / sync / test / deploy / library / status |
| `scripts/nas/jellyfin-tree.py` | NAS(Python 3.8)에서 실행: 파일명 규칙으로 분류 → 하드링크 생성·정리. `--list`로 PC에서 오프라인 미리보기 |
| `scripts/register-sync-task.ps1` | 작업 스케줄러 `JellyfinNasTreeSync`(매일 05:30) 등록 |
| `scripts/nas/create-jellyfin-user.sh` | NAS(DSM 7)에서 sudo: `jellyfin` 계정 생성·비밀번호 갱신, `video` RO 공유권한 + ACL `r-x---a-R-c--` |

분류 규칙 (`jellyfin-tree.py`)
| 규칙 | 예 | 결과 |
|---|---|---|
| `SxxEyy` | `Game.of.Thrones.S01E01…mkv` | `tv/Game of Thrones/Season 01/<원래 이름>` |
| 국내 방송 `쇼.E회차.YYMMDD[.부제]`, `쇼.YYMMDD.부제`, `쇼.E회차.부제.YYMMDD` | `한국인의 밥상.E365.180510.720p-NEXT.mp4` | `tv/한국인의 밥상/한국인의 밥상 S01E365 2018-05-10.mp4` |
| 번호만 있는 시리즈 폴더(5개 이상, 80%가 같은 접두어+번호) | `Story.of.Yanxi.Palace…/01.mp4` | `tv/Story of Yanxi Palace/… S01E01.mp4` |
| 폴더명에 뮤비/MV | `① 한국 걸그룹 뮤비모음…/001_….mp4` | `musicvideos/…` |
| `sample` 파일 | `sample.mkv`, `Sample-1.mkv` | 제외 |
| 나머지 | 맨 위 낱개 파일은 `<이름>/` 폴더로 감쌈 | `movies/…` |
- `[JTBC]` 같은 채널 태그는 쇼 이름에서 빼고, 띄어쓰기만 다른 쇼 이름은 가장 많이 쓰인 표기로 합친다. 같은 회차가 두 번 있으면 `[2]`.
- 자막(`.srt/.smi/.ass…`)은 영상 이름에 맞춰 같이 링크. 2026-12-07 결과: 영화 160, TV 1,293(쇼 174), 뮤비 433, 제외 5, 자막 195.

음악 (2026-12-07)
- NAS `music` 공유폴더(48GB, mp3 4,886 + flac 507)를 원본 그대로 `/media/nas-music`에 마운트, 라이브러리 "NAS 음악"(music). 음악은 파일 태그(아티스트·앨범)로 정리되므로 하드링크 트리가 필요 없다.
- 권한: `sudo sh jellyfin-nas/create-jellyfin-user.sh jellyfin music` — 계정이 있고 비밀번호 파일이 없으면 비밀번호는 그대로 두고 권한만 추가.
- 알려진 점: 일부 폴더명이 CP949로 저장돼 폴더 보기에서 깨질 수 있음(곡·앨범명은 태그 기준). `[FLAC+MP3]` 폴더는 같은 곡이 두 형식으로 있어 중복 표시. `video` 안의 음악 폴더 2개는 미포함.

운영 메모
- 비밀번호를 바꾸려면 `.env`의 `NAS_SMB_PASS`를 비우고 `prepare` → NAS sudo 스크립트 → `docker compose down && docker volume rm jellyfin_nas_video && docker compose up -d` (CIFS 옵션은 볼륨 생성 시 고정).
- NAS가 꺼져 있거나 Tailscale이 끊기면 마운트 실패로 **컨테이너가 시작되지 않는다** → 헬스체크 `jellyfin-ct`/`jellyfin-http`(매일 08:10)로 감지, NAS 복구 후 `docker start jellyfin`.
- 새 파일은 `sync`(매일 05:30)가 트리에 링크하고 스캔을 건다. 바로 반영: `scripts/nas-video.sh sync`. 원본을 지우면 다음 sync 때 링크도 지워진다(그 전까지는 링크가 용량을 붙잡고 있음).
- 분류가 틀린 파일은 원본 이름을 규칙에 맞게 고치거나 `jellyfin-tree.py` 규칙을 고친 뒤 `--list` 미리보기 → `sync`.
- 트리 전체 되돌리기: NAS 에서 `rm -rf /volume1/video/.jellyfin` (링크만 지워지고 원본은 그대로).

### 인식 점검 리포트
```bash
python3 -I scripts/library-report.py --out /tmp/report.md   # 스캔 끝난 뒤
```
영화 미매칭(TMDB/IMDb 없음)·묶인 파일, TV 미매칭 시리즈·시리즈별 에피소드 수 vs 트리 파일 수, 음악 태그 누락 곡 수.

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
| 15 | 실시간 감시·챕터·트릭플레이 이미지 끔 | 2TB를 SMB로 전부 읽는 썸네일 추출은 CPU·네트워크 부하가 큼 | — |
| 16 | 원본 재정리 대신 **하드링크 트리**로 영화/TV/뮤비 분리 | 맨 위에 1,100여 개 회차 파일이 영화와 섞여 있어 폴더 지정만으로는 분리 불가. NAS의 Plex 등이 같은 원본을 쓰므로 이동·이름변경 금지. 같은 btrfs 공유폴더라 하드링크는 용량 0, `.` 폴더라 Plex·DSM 색인 제외 | 원본을 직접 정리하게 되면 트리 대신 원본 폴더를 마운트 |
| 17 | 트리 루트를 별도 CIFS 경로(`video/.jellyfin`)로 마운트 | 컨테이너 경로에 `.`이 없어 Jellyfin 숨김 경로 규칙과 무관 | — |
| 19 | 라디오는 M3U 튜너 + 자체 중계기(`radio-proxy`) | KBS·MBC·SBS·CPBC 는 유효기간 있는 토큰 주소라 고정 M3U 로는 끊김. 중계기가 재생 때마다 발급, 매시간 점검해 죽은 채널 제외 | 방송사 API 변경 시 `/health` 503 → 수정 |
| 18 | 음악은 `music` 공유폴더를 원본 그대로 별도 볼륨으로 | 음악 라이브러리는 태그 기반이라 폴더 정리가 불필요. 볼륨을 나눠 공유폴더별 권한·장애를 분리 | NAS 불통 시 볼륨이 하나 더 늘어 기동 실패 조건도 같음 |
| 20 | 부팅 시 마운트 실패는 기존 10분 감시 작업에 `jf_watch.py` 를 붙여 자동 `docker start` | `unless-stopped` 가 마운트 실패를 재시도하지 않음. Docker Desktop 기동 순서를 Tailscale 뒤로 미루는 것은 Windows 에서 보장하기 어렵고, 새 예약 작업을 늘리지 않으려고 기존 Watchdog 에 붙임. NAS 가 닿을 때만 시작해 헛시도 방지 | NAS 장애가 길어지면 카톡으로 알림 → 잦으면 ADR 11 대안(로컬·NAS 컨테이너 분리) |

## 남은 작업
- [ ] 관리자 PowerShell에서 `network.ps1` 실행(방화벽 규칙)
- [x] 초기 마법사 (관리자 계정) — 로컬 라이브러리 4개는 미등록
- [x] NAS `video` 공유폴더 연결 (2026-12-07)
- [x] TV·뮤직비디오 라이브러리 분리 (하드링크 트리, 2026-12-07)
- [x] 부팅 시 NAS 마운트 실패 자동 기동 (`jf_watch.py`, 2026-12-07)
- [ ] `register-sync-task.ps1` 실행 (매일 sync)
- [ ] 외장 HDD 연결 → 드라이브 문자 M: 고정 → `install.ps1 -MediaRoot M:\Media`
- [ ] Galaxy S23 LAN / Tailnet 재생 테스트, Direct Play·CPU 사용률 측정
- [ ] 백업 작업 스케줄(작업 스케줄러 또는 n8n), 백업 대상을 별도 디스크로
- [ ] n8n: `/health` 5분 체크, 디스크 용량 알림
- [ ] 안정화 후 `JELLYFIN_TAG` 고정
