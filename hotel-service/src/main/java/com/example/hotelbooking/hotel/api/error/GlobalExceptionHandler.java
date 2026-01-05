package com.example.hotelbooking.hotel.api.error;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // 404/409/400 которые ты кидаешь сам через ResponseStatusException
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleRse(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;

        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                ex.getReason() != null ? ex.getReason() : status.getReasonPhrase(),
                null
        );

        logAtLevel(status, "rse", ex, body);
        return ResponseEntity.status(status).body(body);
    }

    // ✅ FIX: Method Security (Spring Security 6) кидает AuthorizationDeniedException
    // и если его не обработать — улетит в fallback(Exception) и станет 500.
    @ExceptionHandler(AuthorizationDeniedException.class)
    public ResponseEntity<ApiError> handleAuthorizationDenied(
            AuthorizationDeniedException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.FORBIDDEN;

        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                "Forbidden",
                Map.of("exception", ex.getClass().getSimpleName())
        );

        logAtLevel(status, "authz_denied", ex, body);
        return ResponseEntity.status(status).body(body);
    }

    // (опционально, но полезно): если где-то вылетит AuthenticationException вне entryPoint
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthentication(
            AuthenticationException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;

        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                "Unauthorized",
                Map.of("exception", ex.getClass().getSimpleName())
        );

        logAtLevel(status, "authn", ex, body);
        return ResponseEntity.status(status).body(body);
    }

    // валидация @Valid
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> details.putIfAbsent(fe.getField(), fe.getDefaultMessage()));

        HttpStatus status = HttpStatus.BAD_REQUEST;
        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                "Validation failed",
                details
        );

        logAtLevel(status, "validation", ex, body);
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Любые нарушения уникальности / FK / not-null и т.п. -> 409 Conflict (а не 500)
     */
    @ExceptionHandler({
            DataIntegrityViolationException.class,
            ConstraintViolationException.class,
            JpaSystemException.class,
            TransactionSystemException.class,
            PersistenceException.class
    })
    public ResponseEntity<ApiError> handleDbConflicts(Exception ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;

        String message = "Conflict: database constraint violation";

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("exception", ex.getClass().getSimpleName());
        Throwable root = mostSpecificCause(ex);
        if (root != null) {
            details.put("rootCause", root.getClass().getSimpleName());
            details.put("rootMessage", safeMsg(root.getMessage()));
        }

        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                message,
                details
        );

        logAtLevel(status, "db_conflict", ex, body);
        return ResponseEntity.status(status).body(body);
    }

    // fallback: всё остальное -> 500
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleAny(Exception ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;

        ApiError body = new ApiError(
                Instant.now(),
                request.getRequestURI(),
                status.value(),
                status.getReasonPhrase(),
                RequestIdExtractor.getOrNa(request),
                "Unexpected error",
                Map.of("exception", ex.getClass().getSimpleName())
        );

        log.error("unexpected error: path={} requestId={}", body.path(), body.requestId(), ex);
        return ResponseEntity.status(status).body(body);
    }

    private static Throwable mostSpecificCause(Throwable t) {
        Throwable cur = t;
        Throwable next;
        while ((next = cur.getCause()) != null && next != cur) {
            cur = next;
        }
        return cur == t ? null : cur;
    }

    private static String safeMsg(String msg) {
        if (msg == null) return null;
        return msg.length() > 400 ? msg.substring(0, 400) : msg;
    }

    private void logAtLevel(HttpStatus status, String tag, Exception ex, ApiError body) {
        if (status.is4xxClientError()) {
            log.info("{}: status={} path={} requestId={} msg={}",
                    tag, body.status(), body.path(), body.requestId(), body.message());
            log.debug("{} details", tag, ex);
        } else {
            log.warn("{}: status={} path={} requestId={} msg={}",
                    tag, body.status(), body.path(), body.requestId(), body.message(), ex);
        }
    }
}
