package com.lab.backend.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 사용자가 없을 때 던진다. @ResponseStatus 덕분에 Spring이 404로 응답한다.
 * (다음 단계에서 @RestControllerAdvice로 에러 응답 형식을 통일한다)
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(Long id) {
        super("User not found: id=" + id);
    }
}
