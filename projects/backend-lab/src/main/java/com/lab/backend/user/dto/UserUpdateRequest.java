package com.lab.backend.user.dto;

/** 사용자 수정 요청 본문(PUT: 수정 가능한 필드 전체를 보낸다). */
public record UserUpdateRequest(String name, String email) {}
