# Audiobookshelf 팟캐스트 서버 (NucBox_K12)

팟캐스트 구독·새 에피소드 자동 다운로드·이어듣기. Jellyfin 은 팟캐스트 구독 기능이 없어 별도 서비스로 운영한다(2026-12-07).

| 항목 | 값 |
|---|---|
| 배포 | `D:\Docker\audiobookshelf` (이 폴더 복사), 이미지 `ghcr.io/advplyr/audiobookshelf` (설치 시 2.38.0) |
| 접속 | LAN `http://<NUC>:13378`, tailnet `https://<host>.<tailnet>.ts.net:10000` (Tailscale Serve) |
| 저장 | DB `config/`, 표지·백업 `metadata/` (SSD), 에피소드 `D:\Media\Podcasts` → `/podcasts` |
| 계정 | `root` — 비밀번호는 `.env` 의 `ABS_ROOT_PASS` (생성값, 첫 로그인 후 변경 권장 → `.env` 도 맞추기) |
| 라이브러리 | "팟캐스트" (podcast, iTunes 검색 지역 kr) |

## 설치
```bash
# WSL
D=/mnt/d/Docker/audiobookshelf; mkdir -p $D/config $D/metadata /mnt/d/Media/Podcasts
cp docker-compose.yml .env.example $D/ && cp $D/.env.example $D/.env   # ABS_ROOT_PASS 채우기(영숫자)
(cd /mnt/c && docker.exe compose --project-directory 'D:\Docker\audiobookshelf' up -d)
python3 -I scripts/setup.py          # root 생성·라이브러리·한국어 (멱등)
"/mnt/c/Program Files/Tailscale/tailscale.exe" serve --bg --https=10000 http://127.0.0.1:13378
```

## 사용
- 로그인: 아이디 `root`, 비밀번호는 `.env` 의 `ABS_ROOT_PASS` (화면에 띄우지 않고 복사):
  `grep '^ABS_ROOT_PASS=' /mnt/d/Docker/audiobookshelf/.env | cut -d= -f2 | tr -d '\r\n' | clip.exe`
  첫 로그인 뒤 설정 → 사용자에서 변경 → Vaultwarden 보관 → `.env` 도 맞춤(`setup.py` 재실행용).
- 처음엔 비어 있는 게 정상: 구독 전에는 라이브러리 항목 0개.
- 웹/앱 → 라이브러리 "팟캐스트" → **검색**(iTunes, 한국) 또는 RSS 주소 → 추가 시 "새 에피소드 자동 다운로드" 켜기, 보관 개수(예: 최근 20개) 지정.
- 앱: Android/iOS "Audiobookshelf" → 서버 주소에 tailnet URL.

## 결정
| # | 결정 | 이유 |
|---|---|---|
| 1 | 팟캐스트는 Jellyfin 대신 Audiobookshelf | Jellyfin 에 RSS 구독·자동 다운로드가 없음. ABS 는 구독·이어듣기·전용 앱 제공 |
| 2 | 에피소드는 NUC 로컬 `D:\Media\Podcasts` | 쓰기가 필요(NAS 마운트는 읽기 전용 계정), D: 여유 700GB+ |
| 3 | tailnet HTTPS 10000 | 443=Vaultwarden, 8443=Jellyfin 사용 중 |
| 4 | 헬스체크 `abs-ct`·`abs-http` | 다른 서비스와 같은 08:10 점검 |
- 백업: ABS 내장 자동 백업(설정 → 백업, `metadata/backups`).
