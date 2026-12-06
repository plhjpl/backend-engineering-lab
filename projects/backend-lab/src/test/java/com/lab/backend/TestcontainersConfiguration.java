package com.lab.backend;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 통합 테스트용 컨테이너. @ServiceConnection이 컨테이너의 주소·포트·계정을
 * spring.datasource.* 대신 연결 정보로 넣어 준다 → 테스트는 lab-postgres 없이 Docker만 있으면 돈다.
 *
 * 운영과 같은 이미지(postgres:17)를 써서 "H2에서는 됐는데 PostgreSQL에서 안 되는" 차이를 없앤다.
 * 같은 설정의 테스트 컨텍스트는 Spring이 캐시하므로 컨테이너도 재사용된다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17");
    }

    /** Redis 전용 모듈 없이 범용 컨테이너로 띄우고, name="redis"로 연결 정보 종류를 알려 준다. */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7").withExposedPorts(6379);
    }
}
