package com.example.recruitment_service.exception;

import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> handleApiException(ApiException exception) {
        return response(exception.getStatus(), exception.getMessage(), exception.getCode());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .orElse("Request validation failed");
        return response(HttpStatus.BAD_REQUEST, message);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> handleConflict(DataIntegrityViolationException exception) {
        return response(HttpStatus.CONFLICT, "An recruitment for this job already exists", "CONFLICT");
    }

    @ExceptionHandler(CallNotPermittedException.class)
    ResponseEntity<Map<String, Object>> handleCircuitOpen(CallNotPermittedException exception) {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Dịch vụ liên kết tạm thời gián đoạn, vui lòng thử lại sau",
                "SERVICE_UNAVAILABLE");
    }

    @ExceptionHandler(RestClientException.class)
    ResponseEntity<Map<String, Object>> handleUpstream(RestClientException exception) {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Dịch vụ liên kết tạm thời không khả dụng, vui lòng thử lại sau",
                "SERVICE_UNAVAILABLE");
    }

    private ResponseEntity<Map<String, Object>> response(HttpStatus status, String message) {
        return response(status, message, status.name());
    }

    private ResponseEntity<Map<String, Object>> response(HttpStatus status, String message, String code) {
        return ResponseEntity.status(status).body(Map.of(
                "timestamp", LocalDateTime.now(),
                "status", status.value(),
                "error", status.getReasonPhrase(),
                "code", code,
                "message", message));
    }
}
