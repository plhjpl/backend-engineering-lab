package com.lab.backend.task.dto;

import jakarta.validation.constraints.NotNull;

import com.lab.backend.task.TaskStatus;

/** 상태 변경 요청. 없는 상태 값("DOING" 등)은 JSON 변환 단계에서 400이 된다. */
public record TaskStatusUpdateRequest(
        @NotNull(message = "상태는 필수입니다")
        TaskStatus status
) {}
