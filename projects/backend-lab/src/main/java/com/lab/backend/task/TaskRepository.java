package com.lab.backend.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TaskRepository extends JpaRepository<Task, Long> {

    /** 사용자별 업무 페이지: where t.user_id = ? order by ... limit/offset (조인 없음, FK 컬럼으로 바로 거른다) */
    Page<Task> findByUserId(Long userId, Pageable pageable);

    /**
     * 전체 업무 페이지 + 작성자 정보를 한 번의 SELECT로 가져온다.
     * @EntityGraph는 user를 fetch join으로 함께 읽는다 → N+1 없음.
     * countQuery는 페이지 정보(totalElements)용. 조인이 필요 없으므로 따로 적어 가볍게 한다.
     * (비교용: 상속받은 findAll(Pageable)을 쓰면 업무마다 사용자 SELECT가 추가로 나간다 = N+1)
     */
    @EntityGraph(attributePaths = "user")
    @Query(value = "select t from Task t", countQuery = "select count(t) from Task t")
    Page<Task> findAllWithUser(Pageable pageable);
}
