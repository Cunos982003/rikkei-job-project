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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogService auditLogService;

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    @Operation(summary = "Ghi nhận event")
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

    @Operation(summary = "Lấy tổng hợp")
    @GetMapping("/logs/summary")
    public ResponseEntity<ApiResponse<AuditLogSummaryResponse>> getSummary(Authentication authentication) {
        ResponseEntity<ApiResponse<AuditLogSummaryResponse>> authError = checkAuditViewerRole(authentication);
        if (authError != null) {
            return authError;
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê nhật ký kiểm toán thành công", auditLogService.getSummary()));
    }

    @Operation(summary = "Lấy nhật ký")
    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<PageData<AuditLogResponse>>> getLogs(
            Authentication authentication,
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
        ResponseEntity<ApiResponse<PageData<AuditLogResponse>>> authError = checkAuditViewerRole(authentication);
        if (authError != null) {
            return authError;
        }
        PageData<AuditLogResponse> result = auditLogService.searchLogs(
                actorType, actorId, action, targetType, targetId, traceId, keyword, from, to, page, size, authorizationHeader);
        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký kiểm toán thành công", result));
    }

    @Operation(summary = "Xuất nhật ký")
    @GetMapping("/logs/export")
    public ResponseEntity<?> exportLogs(
            Authentication authentication,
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
        ResponseEntity<ApiResponse<Object>> authError = checkAuditViewerRole(authentication);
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
                token.trim().getBytes(StandardCharsets.UTF_8),
                internalServiceToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    private <T> ResponseEntity<ApiResponse<T>> checkAuditViewerRole(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        boolean allowed = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> "ROLE_ADMIN".equals(role) || "ROLE_STAFF".equals(role));
        if (!allowed) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Bạn không có quyền xem nhật ký kiểm toán"));
        }
        return null;
    }
}
