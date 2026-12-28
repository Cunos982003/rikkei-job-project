package com.example.recruitment_service.exception;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.OptimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> handleApiException(ApiException exception) {
        return response(exception.getStatus(), exception.getMessage(), exception.getCode());
    }

    @ExceptionHandler(InvalidEvaluationLinkException.class)
    ResponseEntity<Map<String, Object>> handleInvalidLink(InvalidEvaluationLinkException ex) {
        return response(HttpStatus.GONE, ex.getMessage(), "EVALUATION_LINK_EXPIRED");
    }

    @ExceptionHandler(UnauthorizedException.class)
    ResponseEntity<Map<String, Object>> handleUnauthorized(UnauthorizedException ex) {
        return response(HttpStatus.UNAUTHORIZED, ex.getMessage(), "UNAUTHORIZED");
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        HttpStatusCode statusCode = ex.getStatusCode();
        HttpStatus resolved = HttpStatus.resolve(statusCode.value());
        HttpStatus status = resolved != null ? resolved : HttpStatus.INTERNAL_SERVER_ERROR;
        String message = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : status.getReasonPhrase();
        return response(status, message, status.name());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex) {
        return response(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này", "FORBIDDEN");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return response(
                HttpStatus.BAD_REQUEST,
                "Tham số '" + ex.getName() + "' không đúng định dạng",
                "INVALID_PARAMETER");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return response(
                HttpStatus.BAD_REQUEST,
                "Dữ liệu gửi lên không đúng định dạng (kiểm tra lại giá trị số hoặc ngày giờ)",
                "INVALID_REQUEST_BODY");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .orElse("Dữ liệu gửi lên không hợp lệ");
        return response(HttpStatus.BAD_REQUEST, message, "VALIDATION_ERROR");
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    ResponseEntity<Map<String, Object>> handleOptimisticLock(Exception exception) {
        return response(
                HttpStatus.CONFLICT,
                "Dữ liệu vừa được cập nhật đồng thời bởi thao tác khác, vui lòng tải lại và thử lại",
                "OPTIMISTIC_LOCK_CONFLICT");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> handleConflict(DataIntegrityViolationException exception) {
        return response(HttpStatus.CONFLICT, "Hồ sơ ứng tuyển cho vị trí này đã tồn tại hoặc dữ liệu bị xung đột", "CONFLICT");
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

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> handleUnexpected(Exception exception) {
        log.error("Lỗi hệ thống không xác định trong recruitment-service", exception);
        return response(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Đã xảy ra lỗi hệ thống, vui lòng thử lại sau",
                "INTERNAL_SERVER_ERROR");
    }

    private ResponseEntity<Map<String, Object>> response(HttpStatus status, String message, String code) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("statusCode", status.value());
        body.put("message", message);
        body.put("data", null);
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("code", code != null ? code : status.name());
        return ResponseEntity.status(status).body(body);
    }
}
