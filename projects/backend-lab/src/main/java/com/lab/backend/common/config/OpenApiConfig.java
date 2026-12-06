package com.lab.backend.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

/** Swagger UI 상단에 보이는 API 정보. 엔드포인트 목록은 컨트롤러에서 자동으로 만든다. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI backendLabOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Backend Lab API")
                .description("사용자·업무 관리 학습용 API. 에러는 RFC 9457 ProblemDetail(application/problem+json).")
                .version("0.0.1"));
    }
}
