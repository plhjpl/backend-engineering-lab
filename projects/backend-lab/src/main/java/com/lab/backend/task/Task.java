package com.lab.backend.task;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.lab.backend.user.User;

/**
 * tasks 테이블 Entity. 업무 → 사용자 방향(N:1)만 매핑한다(단방향).
 * User 쪽에 List<Task>를 두지 않는 이유: 사용자 조회마다 업무 목록이 딸려 오는 실수를 막고,
 * 업무 목록은 페이지 단위로 TaskRepository에서 따로 조회하기 위해서다.
 */
@Entity
@Table(name = "tasks")
public class Task {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * @ManyToOne의 기본값은 EAGER(즉시 로딩)다. EAGER는 목록 조회 때 N+1을 숨겨서 만들기 쉬우므로
     * LAZY로 두고, 사용자 정보가 필요한 조회에서만 fetch join(@EntityGraph)으로 함께 가져온다.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)   // ORDINAL(숫자)은 enum 순서를 바꾸면 데이터 의미가 바뀐다.
    @Column(nullable = false, length = 20)
    private TaskStatus status;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Task() {
    }

    public Task(User user, String title, String description, LocalDate dueDate) {
        this.user = user;
        this.title = title;
        this.description = description;
        this.dueDate = dueDate;
        this.status = TaskStatus.TODO;
        this.createdAt = Instant.now();
    }

    public void changeStatus(TaskStatus status) {
        this.status = status;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public TaskStatus getStatus() { return status; }
    public LocalDate getDueDate() { return dueDate; }
    public Instant getCreatedAt() { return createdAt; }
}
