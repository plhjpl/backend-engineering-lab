package com.lab.backend.common.error;

import java.net.URI;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.lab.backend.user.DuplicateEmailException;
import com.lab.backend.user.UserNotFoundException;

/**
 * 모든 컨트롤러의 예외를 한곳에서 RFC 9457 ProblemDetail(application/problem+json)로 바꾼다.
 *
 * ResponseEntityExceptionHandler를 상속하면 Spring MVC 표준 예외
 * (잘못된 JSON, 타입 불일치, 없는 URL, 지원하지 않는 메서드 등)도 같은 형식으로 응답한다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 필드 하나의 검증 오류. 응답의 "errors" 배열 원소가 된다. */
    public record FieldError(String field, String message) {}

    /** @Valid 검증 실패 → 400. 어느 필드가 왜 틀렸는지 errors에 담는다. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldError(e.getField(), e.getDefaultMessage()))
                .sorted((a, b) -> a.field().compareTo(b.field()))
                .toList();

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다");
        problem.setTitle("Validation failed");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Spring 표준 예외와 검증 오류는 모두 이 메서드를 거친다.
     * Spring 7은 instance(오류가 난 요청 경로)를 채우지 않으므로 여기서 넣는다.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        // 일부 표준 예외(없는 URL, 허용 안 된 메서드 등)는 body 없이 넘어오므로 예외의 ProblemDetail을 쓴다.
        if (body == null && ex instanceof ErrorResponse errorResponse) {
            body = errorResponse.getBody();
        }
        if (body instanceof ProblemDetail problem && request instanceof ServletWebRequest servletRequest) {
            withInstance(problem, servletRequest.getRequest());
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }

    /** 없는 사용자 → 404 */
    @ExceptionHandler(UserNotFoundException.class)
    public ProblemDetail handleUserNotFound(UserNotFoundException ex, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("User not found");
        return withInstance(problem, request);
    }

    /** 이메일 중복 → 409 Conflict (요청 형식은 맞지만 현재 상태와 충돌) */
    @ExceptionHandler(DuplicateEmailException.class)
    public ProblemDetail handleDuplicateEmail(DuplicateEmailException ex, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Duplicate email");
        return withInstance(problem, request);
    }

    /**
     * DB 제약 조건 위반(유니크 인덱스 등) → 409.
     * 애플리케이션 검사를 동시에 통과한 요청이 DB에서 막힌 경우다. 제약 이름·SQL은 응답에 넣지 않는다.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("DB 제약 조건 위반: {}", ex.getMostSpecificCause().getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "다른 데이터와 충돌합니다(중복 등)");
        problem.setTitle("Data conflict");
        return withInstance(problem, request);
    }

    /**
     * 예상하지 못한 예외 → 500. 내부 메시지·스택트레이스는 응답에 넣지 않고 로그에만 남긴다
     * (클래스명·SQL 등 내부 정보가 외부로 새지 않게).
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("처리되지 않은 예외", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다");
        problem.setTitle("Internal server error");
        return withInstance(problem, request);
    }

    private static ProblemDetail withInstance(ProblemDetail problem, HttpServletRequest request) {
        if (problem.getInstance() == null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        return problem;
    }
}
