package com.lab.backend.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 사용자 생성 요청 본문. 클라이언트가 보낼 수 있는 필드만 둔다(id·생성 시각은 서버가 정함).
 * 검증 어노테이션은 Controller의 @Valid가 있을 때 실행된다.
 */
public record UserCreateRequest(
        @NotBlank(message = "이름은 필수입니다")
        @Size(max = 50, message = "이름은 50자 이하여야 합니다")
        String name,

        @NotBlank(message = "이메일은 필수입니다")
        @Email(message = "이메일 형식이 올바르지 않습니다")
        @Size(max = 100, message = "이메일은 100자 이하여야 합니다")
        String email
) {}
