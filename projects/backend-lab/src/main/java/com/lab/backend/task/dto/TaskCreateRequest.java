package com.lab.backend.task.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 업무 생성 요청. 상태는 항상 TODO로 시작하므로 받지 않는다. */
public record TaskCreateRequest(
        @NotBlank(message = "제목은 필수입니다")
        @Size(max = 100, message = "제목은 100자 이하여야 합니다")
        String title,

        @Size(max = 1000, message = "설명은 1000자 이하여야 합니다")
        String description,

        LocalDate dueDate      // "2026-12-31" 형식, 없어도 됨
) {}
