# arr 스택 — 요청부터 Jellyfin 재생까지 자동화

Synology NAS(DSM 7.2)에서 **Prowlarr · Sonarr · Radarr · Seerr** 를 Container Manager 프로젝트 `arr` 로 돌리고,
다운로드는 NAS 의 **Download Station(DS)** 이 받고, 재생은 NucBox_K12 의 **Jellyfin**(`../jellyfin`)이 한다.

```
Seerr(요청) → Radarr/Sonarr → Prowlarr(인덱서) → Download Station(받기)
                    └─ 완료 → 하드링크로 정리 (/volume1/arr/movies, /tv) → Jellyfin(읽기 전용 CIFS)
```

`docker-compose.yml` 은 NAS 의 `/volume1/docker/arr/docker-compose.yml` 사본이다. 비밀(API 키·비밀번호)은 이 저장소에 두지 않는다.

## 폴더와 하드링크

공유폴더 `arr` 하나를 컨테이너에 `/data` 로 통째로 마운트한다 (`downloads`, `movies`, `tv`).
받는 곳과 정리하는 곳이 같은 볼륨·같은 마운트여야 하드링크가 되고, 시딩을 유지한 채 용량 중복 없이 정리된다.
DS 의 기본 대상 폴더는 `arr/downloads`.

## 연결 포인트 (설정 화면에서 한 번만)

| 연결 | 설정 |
|---|---|
| Prowlarr → Sonarr/Radarr | Prowlarr 설정 → Apps (서버 이름은 서비스명 `sonarr`/`radarr`, API 키 입력) |
| Sonarr/Radarr → DS | 다운로드 클라이언트 "Download Station" (호스트 NAS LAN IP, 포트 5000), Directory 는 **비운다** |
| 경로 매핑 | Remote Path Mapping: 원격 `/volume1/arr/downloads/` → 로컬 `/data/downloads/` (호스트 = NAS LAN IP) |
| Sonarr/Radarr → Jellyfin | Connect "Emby / Jellyfin" (Jellyfin 주소, API 키). 경로가 달라(`/data/...` vs `/media/arr/...`) 알림만으론 스캔이 안 되므로 Jellyfin 에 **미디어 라이브러리 스캔 15분 주기** 추가 |
| Seerr | Jellyfin 로그인, Radarr/Sonarr 연결 |

## 겪은 문제와 해결 (재발 방지)

1. **Radarr 가 넣은 DS 작업이 계속 "대기중"** — Radarr/Sonarr 클라이언트 계정이 전용 계정(`arr`)일 때만 발생.
   직접 넣은 작업은 정상. 클라이언트 계정을 `jamespark`(DS 를 쓰는 관리자 계정)로 바꾸니 해결.
   `arr` 계정에서 막히는 정확한 원인은 미확인(관리자 그룹·폴더 권한은 원인 아님).
2. **"동영상 파일을 찾을 수 없습니다"** — DS 는 완료 경로를 `/volume1/arr/downloads/...` 로 보고하는데 컨테이너 안은 `/data/...`. Remote Path Mapping 으로 해결.
3. **하드링크가 아니라 "이동"되고 시딩 안 됨** — DS 의 BT 공유비율 도달(%)이 0 이면 완료 즉시 작업이 끝나 Radarr 가 이동+작업 제거를 한다.
   0 이 아닌 값(예: 100)으로 두면 시딩 중 하드링크(`find -printf '%n'` 링크 수 2).
4. **Jellyfin 라이브러리가 비어 보임** — 위 알림 경로 불일치. 15분 스캔 주기로 해결.
5. **EZTV·1337x** 는 Cloudflare 때문에 FlareSolverr 가 필요 → compose 에 `flaresolverr` 서비스 추가(포트 미공개).
   Prowlarr 설정 > 인덱서 > 프록시 에 FlareSolverr(`http://flaresolverr:8191/`, 태그 `flaresolverr`)를 등록하고 EZTV 에 같은 태그를 붙여 Sonarr 로 동기화 확인.
   1337x 는 저장 단계에서 응답이 없어(Cloudflare 통과 실패) 보류. 한국 콘텐츠는 공개 인덱서로 부족해 비공개 트래커(초대) 필요.
6. **DSM 프로젝트 중지·정리가 적용되지 않음** — 새 서비스는 root 로 `cd /volume1/docker/arr && docker compose up -d <서비스>` 를 작업 스케줄러(트리거된 작업)에서 실행해 반영.

## 검증 결과 (2026-12-08)

- 영화: Seerr/Radarr 요청 → DS 다운로드 → 자동 가져오기 → 하드링크(링크 수 2) → Jellyfin 표시까지 확인.
- TV: Sonarr 에 시리즈를 추가하고 S01E01 을 받아 같은 방식으로 하드링크(링크 수 2) 확인.
- 시더가 적은(10개 안팎) 릴리스는 DS 에서 데이터가 거의 안 와서 오래 걸린다. 테스트에는 시더 20개 이상을 고를 것.

## 확인 명령

```bash
# 하드링크: 링크 수(첫 열)가 2 이상이면 downloads 와 movies/tv 가 같은 파일
find /volume1/arr/downloads /volume1/arr/movies /volume1/arr/tv -type f -printf '%n %s %p\n'
# DS 작업 폴더가 생겼는지, Radarr 의 DS 추적 상태
ls -d /volume1/@download/22*
grep -aE 'DownloadStation|ClientState|hardlink|Moving' /volume1/docker/arr/radarr/logs/radarr.debug.txt | tail
```
