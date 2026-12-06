# 2주차 — Spring Boot REST API 기초

- 기간: 2026-12-06
- 프로젝트: `projects/backend-lab` (Spring Boot 4.2.0, Java 21, 포트 8081)
- 관련 커밋: dde041b(프로젝트·Hello API), b1d3d42(사용자 CRUD), 이번 커밋(검증·에러 응답)

## 1. 학습 목표
Controller–Service–Repository 구조로 사용자 CRUD API를 만들고, 입력 검증과 일관된 에러 응답(RFC 9457 ProblemDetail)을 적용한다.

## 2. 기술 개념
- **계층 분리**: Controller(HTTP·상태 코드) / Service(규칙) / Repository(저장, interface). 3주차에 저장소만 JPA로 바꾼다.
- **DTO(record)**: 요청은 받을 필드만, 응답은 내보낼 필드만. 클라이언트가 id를 정하거나 내부 필드가 노출되는 것을 막는다.
- **Bean Validation**: DTO에 `@NotBlank`·`@Email`·`@Size`, Controller 파라미터에 `@Valid`. `@Valid`가 없으면 어노테이션이 있어도 검사하지 않는다.
- **`@RestControllerAdvice` + `ResponseEntityExceptionHandler`**: 예외 → HTTP 응답 변환을 한곳에 모은다. 상속하면 Spring 표준 예외(깨진 JSON, 타입 불일치, 없는 URL, 405)도 같은 형식이 된다.
- **ProblemDetail (RFC 9457)**: `type`·`title`·`status`·`detail`·`instance` + 확장 필드(`errors`). Content-Type `application/problem+json`.
- **400 vs 409**: 400은 요청 자체가 잘못됨(형식·검증), 409는 요청은 올바르지만 현재 상태와 충돌(이미 있는 이메일).

## 3. 아키텍처
```text
요청 ─▶ UserController ─▶ UserService ─▶ UserRepository ◀─ InMemoryUserRepository
          @Valid DTO        중복 검사(409)
             │ 예외
             ▼
     GlobalExceptionHandler ─▶ ProblemDetail (400/404/405/409/500)
```

## 4. API와 상태 코드
| 요청 | 성공 | 실패 |
|---|---|---|
| POST `/api/users` | 201 + Location | 400 검증, 409 이메일 중복 |
| GET `/api/users` | 200 | |
| GET `/api/users/{id}` | 200 | 404, 400(숫자 아님) |
| PUT `/api/users/{id}` | 200 | 400, 404, 409 |
| DELETE `/api/users/{id}` | 204 | 404 |

에러 응답 예:
```json
{"detail":"입력값이 올바르지 않습니다","instance":"/api/users","status":400,"title":"Validation failed",
 "errors":[{"field":"email","message":"이메일 형식이 올바르지 않습니다"},{"field":"name","message":"이름은 필수입니다"}]}
```

## 5. 실습 명령어
```bash
cd ~/lab/projects/backend-lab
./mvnw test              # MockMvc 테스트 8개
./mvnw spring-boot:run   # 실행 후 http/users.http 요청 1~13, 끝나면 Ctrl+C
```

## 6. 실행 결과
- `./mvnw test`: 8개 통과 (BackendLabApplicationTests 1, UserApiTest 7)
- curl 10가지 확인: 201 / 400(검증) / 400(누락) / 409 / 200(자기 이메일로 수정) / 404 / 400(깨진 JSON) / 400(abc) / 404(없는 URL) / 405 — 모두 ProblemDetail 형식

## 7. 장애 및 해결
| 증상 | 원인 | 해결 |
|---|---|---|
| `/api/users`가 전부 404 | 다른 터미널에서 실행해 둔 **이전 버전** 앱이 8081을 점유. 새 앱은 `Port 8081 was already in use`로 실패 | `ss -ltnp`로 pid 확인 후 종료. 실행한 앱은 Ctrl+C로 끄기 |
| ProblemDetail에 `instance`가 없음 | Spring 7은 자동으로 채우지 않음 | `handleExceptionInternal` 재정의 + 커스텀 핸들러에서 요청 URI 설정. 없는 URL·405처럼 body 없이 오는 예외는 `ErrorResponse.getBody()` 사용 |
| (참고) Boot 4에서 테스트 어노테이션 위치 변경 | 모듈 분리 | `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc` |

## 8. 실무 적용 시 고려사항
- **500 응답에 예외 메시지를 넣지 않는다**: 클래스명·SQL이 외부에 노출된다. 로그에만 남긴다.
- **중복 검사의 경쟁 조건**: "조회 후 저장"은 동시 요청 두 개가 모두 통과할 수 있다. 최종 방어는 DB UNIQUE 제약(3주차)이고, 그 위반 예외도 409로 바꿔야 한다.
- 이메일은 대소문자 무시 비교. DB에서는 `lower(email)` 유니크 인덱스나 저장 시 정규화로 같은 규칙을 맞춘다.
- 에러 응답 형식을 표준으로 정하면 프런트엔드·다른 서비스가 한 가지 방식으로 처리할 수 있다.

## 9. 회고
- 잘못된 입력이 201로 저장되던 문제를 검증으로 막았고, 에러가 왜 났는지 필드 단위로 알려 주게 됐다.
- 테스트를 MockMvc로 자동화해서 다음 주 DB 전환 후에도 같은 동작인지 바로 확인할 수 있다.

## 10. 다음 학습 과제
- 3주차: PostgreSQL + Spring Data JPA + Flyway. `UserRepository`를 JPA로 교체하고 이 테스트가 그대로 통과하는지 확인. 이메일 UNIQUE 제약과 위반 시 409.
