# Backend Engineering Lab

미니 PC(WSL2 + Docker Desktop)에서 진행하는 6개월 Backend · Cloud Native · AI 학습 저장소.

## 구조
- `infra/` — Docker Compose (PostgreSQL, Redis). `.env.example`을 복사해 `.env`를 만든다.
- `projects/` — 실습 프로젝트 (backend-lab, ai-lab)
- `k8s/` — Kubernetes 매니페스트·Helm values (4개월차)
- `scripts/` — 백업·복구 스크립트
- `docs/` — 학습 기록 (architecture, troubleshooting, learning-log, concepts)

## 실행
```bash
cd infra
cp .env.example .env   # 비밀번호 입력
docker compose up -d
docker compose ps
```
