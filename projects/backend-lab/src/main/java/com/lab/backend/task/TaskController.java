package com.lab.backend.task;

import java.net.URI;
import java.util.Set;

import jakarta.validation.Valid;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.lab.backend.common.web.PageResponse;
import com.lab.backend.task.dto.TaskCreateRequest;
import com.lab.backend.task.dto.TaskResponse;
import com.lab.backend.task.dto.TaskStatusUpdateRequest;

/**
 * 업무 API.
 * 목록은 ?page=0&size=20&sort=createdAt,desc 형식(Spring Data Pageable)으로 받는다.
 */
@RestController
@RequestMapping("/api")
public class TaskController {

    /** 정렬에 허용하는 필드. 아무 필드나 받으면 없는 필드로 500이 나거나, 인덱스 없는 정렬로 느려진다. */
    private static final Set<String> SORTABLE = Set.of("id", "createdAt", "dueDate", "status", "title");

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping("/users/{userId}/tasks")
    public ResponseEntity<TaskResponse> create(@PathVariable Long userId,
                                               @Valid @RequestBody TaskCreateRequest request) {
        TaskResponse created = taskService.create(userId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/tasks/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** 기본: 20개씩, 최신순. createdAt이 같은 행이 페이지 경계에서 흔들리지 않게 id를 2차 정렬로 둔다. */
    @GetMapping("/users/{userId}/tasks")
    public PageResponse<TaskResponse> listByUser(
            @PathVariable Long userId,
            @PageableDefault(size = 20, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC)
            Pageable pageable) {
        validateSort(pageable);
        return PageResponse.from(taskService.listByUser(userId, pageable));
    }

    @GetMapping("/tasks")
    public PageResponse<TaskResponse> listAll(
            @PageableDefault(size = 20, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC)
            Pageable pageable) {
        validateSort(pageable);
        return PageResponse.from(taskService.listAll(pageable));
    }

    @GetMapping("/tasks/{id}")
    public TaskResponse get(@PathVariable Long id) {
        return taskService.get(id);
    }

    /** 일부 필드(상태)만 바꾸므로 PUT이 아니라 PATCH */
    @PatchMapping("/tasks/{id}/status")
    public TaskResponse changeStatus(@PathVariable Long id,
                                     @Valid @RequestBody TaskStatusUpdateRequest request) {
        return taskService.changeStatus(id, request.status());
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        taskService.delete(id);
        return ResponseEntity.noContent().build();
    }

    private static void validateSort(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "정렬할 수 없는 필드입니다: " + order.getProperty() + " (가능: " + SORTABLE + ")");
            }
        }
    }
}
