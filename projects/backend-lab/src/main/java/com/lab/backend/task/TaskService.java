package com.lab.backend.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lab.backend.task.dto.TaskCreateRequest;
import com.lab.backend.task.dto.TaskResponse;
import com.lab.backend.user.User;
import com.lab.backend.user.UserNotFoundException;
import com.lab.backend.user.UserRepository;

@Service
@Transactional(readOnly = true)
public class TaskService {

    private final TaskRepository taskRepository;
    private final UserRepository userRepository;

    public TaskService(TaskRepository taskRepository, UserRepository userRepository) {
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public TaskResponse create(Long userId, TaskCreateRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        Task task = taskRepository.save(
                new Task(user, request.title(), request.description(), request.dueDate()));
        return TaskResponse.from(task);
    }

    /** 사용자별 목록. 사용자가 없으면 빈 목록이 아니라 404(잘못된 주소임을 알려 준다). */
    public Page<TaskResponse> listByUser(Long userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new UserNotFoundException(userId);
        }
        return taskRepository.findByUserId(userId, pageable).map(TaskResponse::from);
    }

    /** 전체 목록(작성자 이름 포함). fetch join으로 N+1을 피한다. */
    public Page<TaskResponse> listAll(Pageable pageable) {
        return taskRepository.findAllWithUser(pageable).map(TaskResponse::from);
    }

    public TaskResponse get(Long id) {
        return TaskResponse.from(findTask(id));
    }

    @Transactional
    public TaskResponse changeStatus(Long id, TaskStatus status) {
        Task task = findTask(id);
        task.changeStatus(status);
        return TaskResponse.from(task);
    }

    @Transactional
    public void delete(Long id) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        taskRepository.deleteById(id);
    }

    private Task findTask(Long id) {
        return taskRepository.findById(id).orElseThrow(() -> new TaskNotFoundException(id));
    }
}
