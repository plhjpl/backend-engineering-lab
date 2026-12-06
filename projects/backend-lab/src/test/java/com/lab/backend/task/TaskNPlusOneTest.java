package com.lab.backend.task;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.springframework.transaction.annotation.Transactional;

import com.lab.backend.TestcontainersConfiguration;
import com.lab.backend.task.dto.TaskResponse;
import com.lab.backend.user.User;
import com.lab.backend.user.UserRepository;

/**
 * N+1 문제를 "실행된 SQL 개수"로 확인한다.
 * 사용자 5명이 업무를 1개씩 가진 상태에서 업무 목록 + 작성자 이름을 만든다.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import(TestcontainersConfiguration.class)
@Transactional
class TaskNPlusOneTest {

    static final int USERS = 5;

    @Autowired TaskRepository taskRepository;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager em;
    @Autowired EntityManagerFactory emf;

    Statistics stats;

    @BeforeEach
    void setUp() {
        for (int i = 0; i < USERS; i++) {
            User user = userRepository.save(new User("n1-user" + i, "n1-" + i + "@example.com"));
            taskRepository.save(new Task(user, "task" + i, null, null));
        }
        em.flush();
        em.clear();   // 영속성 컨텍스트(1차 캐시)를 비워야 실제 조회 쿼리가 나간다.
        stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
    }

    @Test
    void findAll은_업무마다_사용자를_따로_조회한다_N더하기1() {
        taskRepository.findAll(PageRequest.of(0, 20)).map(TaskResponse::from).getContent();

        // 업무 목록 1번 + 사용자 5번(업무마다 getUser().getName()에서 LAZY 로딩)
        // Testcontainers의 빈 DB라 정확히 1 + 5
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1 + USERS);
    }

    @Test
    void fetch_join은_한_번에_가져온다() {
        taskRepository.findAllWithUser(PageRequest.of(0, 20)).map(TaskResponse::from).getContent();

        // 업무+사용자 조인 SELECT 1번 (+ 결과가 페이지 크기만큼 차면 count 1번)
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);
    }
}
