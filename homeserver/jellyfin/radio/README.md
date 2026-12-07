# 한국 라디오 → Jellyfin Live TV

`radio-proxy` 컨테이너(Python 표준 라이브러리, `python:3.12-alpine`)가 한국 라디오 150개 채널을 M3U 로 Jellyfin 에 제공한다.
Jellyfin 대시보드 → 라이브 TV → 튜너 "한국 라디오"(M3U, `http://radio-proxy:8098/playlist.m3u`).

```text
Jellyfin(ffmpeg) ──/ch/kbs-1fm.m3u8──▶ radio-proxy ──API──▶ KBS/MBC/SBS/CPBC (토큰 주소 발급)
        │                               └─ 재생목록의 상대 주소를 절대 주소로 바꿔 돌려줌
        └──────────── 세그먼트는 방송사 CDN 에서 직접 ◀──────────────┘
```

| 경로 | 내용 |
|---|---|
| `/playlist.m3u` | 채널 목록. 전국 채널 1~, 지역·공동체 101~. 최근 점검 실패 채널은 자동 제외 |
| `/ch/<id>.m3u8` | HLS: 재생할 때마다 주소 발급(5분 재사용) → 재생목록 반환, 만료 시 새로 받아 재시도 |
| `/ch/<id>.aac` | HLS 아닌 스트림(AFN·공동체 등): 302 |
| `/status`, `/health` | 채널별 점검 결과 / 핵심 6채널(KBS 1R·1FM, MBC 표준·FM4U, SBS 파워, EBS) 정상이면 200 |

## 자동 갱신
- 토큰 주소(KBS·MBC·SBS·CPBC), 날짜코드 주소(부산MBC), 서버 배정(AFN)은 **재생 때마다** 새로 만든다 → 만료 걱정 없음.
- 매시간(`RADIO_CHECK_SEC`) 전 채널 점검: 주소 발급 → 재생목록 → 세그먼트 존재 확인. 실패 채널은 목록에서 빠졌다가 복구되면 다시 들어간다.
  Jellyfin 은 예약 작업 "가이드 새로 고침"(기본 24시간) 때 목록을 다시 읽는다.
- 방송사 API 가 바뀌면 `/health` 503 → 헬스체크 `radio-http` 카톡 알림 → `radio_proxy.py` 의 `resolve_fresh` 수정.

## 운영
```bash
curl -s 127.0.0.1:8098/health
curl -s 127.0.0.1:8098/status | python3 -c 'import sys,json; [print(k,v.get("error")) for k,v in json.load(sys.stdin)["stations"].items() if not v["ok"]]'
python3 -I radio/radio_proxy.py check        # 컨테이너 없이 1회 점검 (WSL)
```
- 채널 추가·삭제: `stations.json` 편집 → `scripts/nas-video.sh deploy` (radio 폴더 복사) → `docker restart radio-proxy` → Jellyfin 가이드 새로 고침.
- 지역 채널 빼기: `.env` 에 `RADIO_REGIONS=main` (또는 `main,부산`) → `docker compose up -d radio-proxy`.
- 찾는 곳: 웹 ☰ → **라이브 TV** → **채널** 탭(가이드 탭은 편성표가 없어 비어 보임). 앱은 홈 화면 설정에서 라이브 TV 섹션 켜기. 라디오 1~31, 지역 101~.
- Jellyfin M3U 형식에는 "라디오" 표시 속성이 없어 TV 채널 목록에 함께 나온다(재생은 오디오만).

## 2026-12-07 첫 점검
150개 중 146~147개 정상. 실패: BBS 대구(404), AFN Daegu(403), 금강FM·한밭FM(404) — 자동 제외.
주소 조사: 방송사 공식 온에어 API·페이지, 공개 자료 [radio.bsod.kr README](https://github.com/bsofdeath/radio.bsod.kr) (코드는 사용하지 않고 주소 정보만 참고).
