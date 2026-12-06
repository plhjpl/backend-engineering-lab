package com.lab.backend.user;

/**
 * 사용자가 없을 때 던진다. 404 응답 변환은 GlobalExceptionHandler가 맡는다.
 */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(Long id) {
        super("사용자를 찾을 수 없습니다: id=" + id);
    }
}
