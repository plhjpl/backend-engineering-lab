package com.lab.backend.user;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA가 실행 시점에 구현체를 만들어 준다.
 * save, findById, findAll, existsById, deleteById 등은 JpaRepository가 기본 제공한다.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * 이메일로 찾는다(대소문자 무시).
     * 메서드 이름 쿼리(findByEmailIgnoreCase)는 upper(email)로 비교해서
     * V1의 lower(email) 유니크 인덱스를 못 탄다. 인덱스와 같은 식을 쓰도록 직접 적는다.
     */
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailLower(@Param("email") String email);
}
