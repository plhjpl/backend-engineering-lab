package com.lab.backend.task;

import com.lab.backend.common.error.NotFoundException;

/** 업무가 없을 때 던진다 → 404 */
public class TaskNotFoundException extends NotFoundException {

    public TaskNotFoundException(Long id) {
        super("Task not found", "업무를 찾을 수 없습니다: id=" + id);
    }
}
