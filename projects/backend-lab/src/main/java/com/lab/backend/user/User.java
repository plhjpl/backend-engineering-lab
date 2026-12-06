package com.lab.backend.user;

import java.time.Instant;

/**
 * 사용자 도메인 객체. 지금은 메모리에만 저장하고, 3주차에 JPA 엔티티로 바꾼다.
 */
public class User {

    private final Long id;
    private String name;
    private String email;
    private final Instant createdAt;

    public User(Long id, String name, String email, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.createdAt = createdAt;
    }

    /** 수정 가능한 값만 바꾼다. id와 생성 시각은 바뀌지 않는다. */
    public void update(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public Instant getCreatedAt() { return createdAt; }
}
