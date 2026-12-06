package com.lab.backend.common.config;

import java.time.Duration;

import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import com.lab.backend.user.dto.UserResponse;

/**
 * Redis 캐시 설정.
 *
 * order: 캐시 프록시를 트랜잭션 프록시 "바깥"에 둔다(숫자가 작을수록 바깥).
 *   → @CacheEvict가 DB 커밋이 끝난 뒤 실행된다. 반대면 "캐시 삭제 → (커밋 전) 다른 요청이 옛 값을 다시 캐시"
 *     하는 틈이 생긴다.
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 1)
public class CacheConfig implements CachingConfigurer {

    public static final String USERS = "users";

    /**
     * users 캐시: 10분 TTL, 값은 UserResponse JSON. Redis 키는 "backend-lab:users::{id}".
     * TTL은 캐시 무효화를 놓쳤을 때(예: DB를 직접 수정) 옛 값이 영원히 남지 않게 하는 안전장치다.
     */
    @Bean
    RedisCacheManagerBuilderCustomizer usersCache(RedisConnectionFactory connectionFactory) {
        return builder -> builder
                // immediateWrites: 캐시 저장(SET)·삭제(UNLINK)를 Redis 응답을 받을 때까지 기다린다.
                // 기본값(false)은 Lettuce 사용 시 비동기라, 수정 직후 조회가 아직 안 지워진 옛 값을 읽을 수 있다
                // (테스트가 가끔 실패해서 Lettuce 명령 로그로 확인함). 왕복 1번(~0.1ms)을 내고 정확성을 택한다.
                .cacheWriter(RedisCacheWriter.create(connectionFactory, writer -> writer.immediateWrites()))
                .withCacheConfiguration(USERS,
                RedisCacheConfiguration.defaultCacheConfig()
                        .entryTtl(Duration.ofMinutes(10))
                        .disableCachingNullValues()
                        .prefixCacheNameWith("backend-lab:")
                        .serializeValuesWith(SerializationPair.fromSerializer(
                                new JacksonJsonRedisSerializer<>(UserResponse.class))));
    }

    /**
     * Redis 장애 시 캐시 오류를 로그만 남기고 무시한다 → 캐시 미스처럼 DB에서 읽는다.
     * 캐시는 "있으면 빠른 것"이지 "없으면 서비스가 멈추는 것"이 되면 안 된다.
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
