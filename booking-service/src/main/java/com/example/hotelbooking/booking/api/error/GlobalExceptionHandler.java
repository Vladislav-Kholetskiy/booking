package com.example.hotelbooking.booking.api.error;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(
            NoResourceFoundException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.NOT_FOUND;

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                "Not Found",
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                null
        );

        log.info("api error: status={} path={} requestId={} msg={}",
                body.status(), body.path(), body.requestId(), body.message());

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(
            ResponseStatusException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                ex.getReason() != null ? ex.getReason() : "Request failed",
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                null
        );

        if (status.is4xxClientError()) {
            log.info("api error: status={} path={} requestId={} msg={}",
                    body.status(), body.path(), body.requestId(), body.message());
        } else {
            log.warn("api error: status={} path={} requestId={} msg={}",
                    body.status(), body.path(), body.requestId(), body.message());
        }

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }

        HttpStatus status = HttpStatus.BAD_REQUEST;

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                "Validation failed",
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                fields
        );

        log.info("validation error: path={} requestId={} fields={}",
                body.path(), body.requestId(), body.fieldErrors());

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<ErrorResponse> handleErrorResponseException(
            ErrorResponseException ex,
            HttpServletRequest request
    ) {
        ProblemDetail pd = ex.getBody();
        int code = pd != null ? pd.getStatus() : 500;
        HttpStatus status = HttpStatus.resolve(code);
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;

        String message = (pd != null && pd.getDetail() != null) ? pd.getDetail() : ex.getMessage();

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                null
        );

        if (status.is4xxClientError()) {
            log.info("api error: status={} path={} requestId={} msg={}",
                    body.status(), body.path(), body.requestId(), body.message());
        } else {
            log.warn("api error: status={} path={} requestId={} msg={}",
                    body.status(), body.path(), body.requestId(), body.message());
        }

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler({
            DataIntegrityViolationException.class,
            ConstraintViolationException.class,
            TransactionSystemException.class,
            PersistenceException.class
    })
    public ResponseEntity<ErrorResponse> handleDbConflicts(
            Exception ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.CONFLICT;

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                "Conflict: database constraint violation",
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                null
        );

        log.info("db conflict: status={} path={} requestId={} ex={}",
                body.status(), body.path(), body.requestId(), ex.getClass().getSimpleName());

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(
            Exception ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                "Unexpected error",
                request.getRequestURI(),
                RequestIdExtractor.getOrNa(request),
                null
        );

        log.error("unexpected error: path={} requestId={}", body.path(), body.requestId(), ex);

        return ResponseEntity.status(status).body(body);
    }
}
