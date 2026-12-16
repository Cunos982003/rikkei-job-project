package com.example.auditservice.controller;

import com.example.auditservice.common.ApiResponse;
import com.example.auditservice.common.PageData;
import com.example.auditservice.dto.AuditEventRequest;
import com.example.auditservice.dto.AuditLogResponse;
import com.example.auditservice.dto.AuditLogSummaryResponse;
import com.example.auditservice.service.AuditLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogService auditLogService;

    @Value("${app.internal.service-token:rikkei-internal-dev-token}")
    private String internalServiceToken;

    @PostMapping({"/events", "/internal/audit-logs"})
    public ResponseEntity<ApiResponse<AuditLogResponse>> recordEvent(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @Valid @RequestBody AuditEventRequest request
    ) {
        if (!isValidInternalToken(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ"));
        }
        AuditLogResponse created = auditLogService.recordEvent(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Ghi nhận sự kiện kiểm toán thành công", created));
    }

    @GetMapping("/logs/summary")
    public ResponseEntity<ApiResponse<AuditLogSummaryResponse>> getSummary(
            @RequestHeader(value = "X-User-Role", required = false) String userRole
    ) {
        ResponseEntity<ApiResponse<AuditLogSummaryResponse>> authError = checkAdminRole(userRole);
        if (authError != null) {
            return authError;
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê nhật ký kiểm toán thành công", auditLogService.getSummary()));
    }

    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<PageData<AuditLogResponse>>> getLogs(
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestParam(value = "actorType", required = false) String actorType,
            @RequestParam(value = "actorId", required = false) UUID actorId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "targetType", required = false) String targetType,
            @RequestParam(value = "targetId", required = false) UUID targetId,
            @RequestParam(value = "traceId", required = false) String traceId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        ResponseEntity<ApiResponse<PageData<AuditLogResponse>>> authError = checkAdminRole(userRole);
        if (authError != null) {
            return authError;
        }
        PageData<AuditLogResponse> result = auditLogService.searchLogs(
                actorType, actorId, action, targetType, targetId, traceId, keyword, from, to, page, size, authorizationHeader);
        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký kiểm toán thành công", result));
    }

    @GetMapping("/logs/export")
    public ResponseEntity<?> exportLogs(
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestParam(value = "format", defaultValue = "csv") String format,
            @RequestParam(value = "actorType", required = false) String actorType,
            @RequestParam(value = "actorId", required = false) UUID actorId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "targetType", required = false) String targetType,
            @RequestParam(value = "targetId", required = false) UUID targetId,
            @RequestParam(value = "traceId", required = false) String traceId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to
    ) {
        ResponseEntity<ApiResponse<Object>> authError = checkAdminRole(userRole);
        if (authError != null) {
            return authError;
        }
        List<AuditLogResponse> logs = auditLogService.exportLogs(
                actorType, actorId, action, targetType, targetId, traceId, keyword, from, to, authorizationHeader);

        if ("json".equalsIgnoreCase(format)) {
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=audit-logs.json")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(logs);
        }

        byte[] csvBytes = auditLogService.exportCsvBytes(logs);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=audit-logs.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csvBytes);
    }

    private boolean isValidInternalToken(String token) {
        if (token == null || internalServiceToken == null || internalServiceToken.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8),
                internalServiceToken.getBytes(StandardCharsets.UTF_8));
    }

    private <T> ResponseEntity<ApiResponse<T>> checkAdminRole(String userRole) {
        if (userRole == null || userRole.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        String normalized = userRole.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        if (!"ADMIN".equals(normalized)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Chỉ Quản trị viên mới có quyền xem nhật ký kiểm toán"));
        }
        return null;
    }
}
