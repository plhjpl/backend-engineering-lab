package com.lab.backend.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import com.lab.backend.TestcontainersConfiguration;
import com.lab.backend.common.config.CacheConfig;
import com.lab.backend.user.dto.UserCreateRequest;
import com.lab.backend.user.dto.UserUpdateRequest;

/**
 * 캐시 동작 확인. @Transactional을 쓰지 않는다(실제로 커밋돼야 캐시 무효화 순서까지 검증된다).
 * 캐시가 응답했다는 증거: DB를 직접 바꿔도(캐시를 우회) 조회 결과가 옛 값 그대로다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class UserCacheTest {

    @Autowired UserService userService;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired CacheManager cacheManager;
    @Autowired StringRedisTemplate redis;

    Long id;

    @BeforeEach
    void setUp() {
        id = userService.create(new UserCreateRequest("캐시", "cache@example.com")).id();
    }

    @AfterEach
    void tearDown() {
        userRepository.deleteById(id);
        cacheManager.getCache(CacheConfig.USERS).evict(id);
    }

    @Test
    void 두_번째_조회는_캐시에서_온다() {
        userService.get(id);                                     // 미스 → DB 조회 후 저장
        assertThat(redis.hasKey("backend-lab:users::" + id)).isTrue();

        jdbc.update("update users set name = '바뀜' where id = ?", id);   // 캐시를 우회한 변경
        assertThat(userService.get(id).name()).isEqualTo("캐시");        // 히트 → 옛 값
    }

    @Test
    void 수정하면_캐시가_지워지고_새_값을_읽는다() {
        userService.get(id);
        userService.update(id, new UserUpdateRequest("새이름", "cache@example.com"));

        assertThat(redis.hasKey("backend-lab:users::" + id)).isFalse();
        assertThat(userService.get(id).name()).isEqualTo("새이름");
    }

    @Test
    void 캐시된_값은_JSON이고_TTL이_있다() {
        userService.get(id);
        String json = redis.opsForValue().get("backend-lab:users::" + id);
        assertThat(json).contains("\"name\":\"캐시\"");
        assertThat(redis.getExpire("backend-lab:users::" + id)).isBetween(1L, 600L);
    }
}
