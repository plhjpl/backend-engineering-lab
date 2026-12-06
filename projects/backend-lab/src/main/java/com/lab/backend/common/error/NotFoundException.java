package com.lab.backend.common.error;

/**
 * "찾는 리소스가 없다" 예외의 공통 부모. GlobalExceptionHandler가 하나의 핸들러로 404를 만든다.
 * 리소스가 늘어나도(User, Task, ...) 핸들러를 추가할 필요가 없다.
 */
public abstract class NotFoundException extends RuntimeException {

    private final String title;

    protected NotFoundException(String title, String message) {
        super(message);
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
