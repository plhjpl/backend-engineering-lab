package com.lab.backend.user;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * users 테이블과 연결된 JPA Entity.
 * 테이블 구조는 Flyway(V1__create_users.sql)가 정하고, ddl-auto: validate가 둘이 맞는지 검사한다.
 */
@Entity
@Table(name = "users")
public class User {

    /** DB의 IDENTITY 컬럼이 번호를 매긴다. INSERT 직후 값이 채워진다. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, length = 100)
    private String email;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** JPA가 조회 결과로 객체를 만들 때 쓰는 기본 생성자. 코드에서는 쓰지 않는다. */
    protected User() {
    }

    public User(String name, String email) {
        this.name = name;
        this.email = email;
        this.createdAt = Instant.now();
    }

    /** 수정은 이 메서드로만 한다. 트랜잭션 안에서 바꾸면 커밋할 때 UPDATE가 자동으로 나간다(변경 감지). */
    public void update(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
