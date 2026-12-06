# Backend Engineering Lab

미니 PC(WSL2 + Docker Desktop)에서 진행하는 6개월 Backend · Cloud Native · AI 학습 저장소.
첫 프로젝트 `backend-lab`은 사용자·업무를 관리하는 REST API다.

## 아키텍처
```text
                        ┌──────────── Docker Compose (name: lab) ─────────────┐
 클라이언트              │                                                      │
 (curl·Swagger UI) ──▶ 127.0.0.1:8081 ─▶ lab-backend (Spring Boot 4.2, Java 21) │
                        │                  │ JPA/Flyway          │ 캐시          │
                        │                  ▼                     ▼               │
                        │              lab-postgres (17)     lab-redis (7)       │
                        │              volume postgres_data  volume redis_data   │
                        └──────────────────────────────────────────────────────┘
 모든 포트는 127.0.0.1에만 열려 있다(외부 네트워크 비노출).
```

| 계층 | 기술 |
|---|---|
| API | Spring MVC, Bean Validation, RFC 9457 ProblemDetail, springdoc(Swagger UI) |
| 데이터 | PostgreSQL 17, Spring Data JPA(Hibernate 7), Flyway 마이그레이션 |
| 캐시 | Redis 7 (사용자 단건 조회, TTL 10분) |
| 테스트 | JUnit 6, Mockito, MockMvc, Testcontainers |
| 배포 | 멀티스테이지 Dockerfile(레이어 분리, non-root), Compose `app` 프로파일 |

## 빠른 시작
필요한 것: Docker(Compose v2). 앱을 직접 빌드·테스트하려면 Java 21.

```bash
git clone git@github.com:plhjpl/backend-engineering-lab.git lab && cd lab/infra
cp .env.example .env            # POSTGRES_PASSWORD= 에 임의 비밀번호 입력
docker compose --profile app up -d --build   # DB + Redis + 앱 전체 실행 (첫 빌드 1~2분)
docker compose --profile app ps              # 3개 모두 healthy 확인
```
- API: http://localhost:8081/api/users
- Swagger UI: http://localhost:8081/swagger-ui.html
- 상태 확인: http://localhost:8081/actuator/health

종료: `docker compose --profile app stop backend` (DB·Redis는 계속 실행)
전체 종료: `docker compose --profile app down` (데이터 볼륨은 유지. **`-v`를 붙이면 DB 데이터가 삭제된다**)

## 개발 모드 (앱은 로컬에서 실행)
```bash
cd infra && docker compose up -d            # DB·Redis만 (프로파일 없이)
cd ../projects/backend-lab
./mvnw spring-boot:run                       # infra/.env의 비밀번호를 자동으로 읽는다
./mvnw verify                                # 테스트 24개 (Docker 필요, lab-postgres는 불필요)
```
> 앱 컨테이너(lab-backend)와 로컬 실행은 둘 다 8081을 쓰므로 동시에 띄울 수 없다.

요청 예시: `projects/backend-lab/http/users.http`, `tasks.http` (IntelliJ/VS Code REST Client)

## API 요약
| 메서드·경로 | 설명 |
|---|---|
| `POST/GET /api/users`, `GET/PUT/DELETE /api/users/{id}` | 사용자 CRUD (이메일 중복 409) |
| `POST/GET /api/users/{userId}/tasks?page&size&sort` | 사용자별 업무 생성·페이지 조회 |
| `GET /api/tasks`, `GET/DELETE /api/tasks/{id}`, `PATCH /api/tasks/{id}/status` | 업무 조회·삭제·상태 변경 |

에러는 모두 `application/problem+json`: `{"title","status","detail","instance","errors"?}`

## 저장소 구조
- `infra/` — Docker Compose (PostgreSQL, Redis, 앱). `.env.example` → `.env`
- `projects/backend-lab/` — Spring Boot 앱 (`Dockerfile`, `src/main/resources/db/migration`)
- `scripts/` — 점검 스크립트 (`check-health.sh`)
- `docs/learning-log/` — 주차별 학습 기록
