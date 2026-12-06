package com.lab.backend.user.dto;

/** 사용자 생성 요청 본문. 클라이언트가 보낼 수 있는 필드만 둔다(id·생성 시각은 서버가 정함). */
public record UserCreateRequest(String name, String email) {}
