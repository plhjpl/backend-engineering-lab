package com.lab.backend.task.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.lab.backend.task.Task;
import com.lab.backend.task.TaskStatus;

/**
 * 업무 응답. userName을 넣기 위해 task.getUser().getName()을 부르는데,
 * user가 아직 로딩되지 않았다면(LAZY) 이 순간 SELECT가 나간다 — N+1의 발생 지점.
 */
public record TaskResponse(Long id, Long userId, String userName, String title, String description,
                           TaskStatus status, LocalDate dueDate, Instant createdAt) {

    public static TaskResponse from(Task task) {
        return new TaskResponse(task.getId(), task.getUser().getId(), task.getUser().getName(),
                task.getTitle(), task.getDescription(), task.getStatus(), task.getDueDate(),
                task.getCreatedAt());
    }
}
