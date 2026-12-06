package com.lab.backend.user.dto;

import java.time.Instant;

import com.lab.backend.user.User;

/** 사용자 응답. 도메인 객체를 그대로 내보내지 않고 공개할 필드만 고른다. */
public record UserResponse(Long id, String name, String email, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getCreatedAt());
    }
}
