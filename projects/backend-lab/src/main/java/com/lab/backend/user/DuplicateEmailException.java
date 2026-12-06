package com.lab.backend.user;

/**
 * 이미 다른 사용자가 쓰는 이메일일 때 던진다. GlobalExceptionHandler가 409 Conflict로 바꾼다.
 */
public class DuplicateEmailException extends RuntimeException {

    public DuplicateEmailException(String email) {
        super("이미 사용 중인 이메일입니다: " + email);
    }
}
