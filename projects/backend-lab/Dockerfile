# syntax=docker/dockerfile:1
# ── 1단계: 빌드 (JDK + Maven) ─────────────────────────────────
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 의존성 목록(pom.xml)만 먼저 복사해 받아 둔다.
# 소스만 바뀌면 이 레이어는 캐시를 그대로 써서 다시 받지 않는다.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q dependency:go-offline

COPY src/ src/
# 테스트는 Testcontainers(Docker 필요)라 이미지 빌드 안에서는 돌리지 않는다 → 빌드 전에 ./mvnw verify로 확인.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q package -DskipTests \
 && cp target/*.jar app.jar \
 && java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ── 2단계: 실행 (JRE만) ───────────────────────────────────────
FROM eclipse-temurin:21-jre
WORKDIR /app

# root가 아닌 전용 사용자로 실행한다(컨테이너 탈출 시 피해 축소).
RUN groupadd --system app && useradd --system --gid app --no-create-home app

# 잘 안 바뀌는 것 → 자주 바뀌는 것 순서로 레이어를 쌓는다.
# 코드만 고치면 마지막 application 레이어(수백 KB)만 새로 만들고 전송한다.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER app
EXPOSE 8081
# 컨테이너 메모리 제한의 75%까지 힙으로 쓴다(고정 -Xmx 대신 제한에 맞춰 자동 조정).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
  CMD curl -fsS http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
