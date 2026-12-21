package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.common.PageData;
import com.example.assessmentservice.entity.ChangeLog;
import com.example.assessmentservice.service.AdminChangeLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/change-logs")
@RequiredArgsConstructor
public class AdminChangeLogController {

    private final AdminChangeLogService adminChangeLogService;

    @Operation(summary = "Lấy thay đổi nhật ký")
    @GetMapping
    public ResponseEntity<ApiResponse<PageData<ChangeLog>>> getChangeLogs(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestParam(required = false) String entity,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID adminIdFilter,
            @RequestParam(required = false) String adminNameFilter,
            @RequestParam(required = false) String adminName,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {

        requireAdmin(adminId, role);

        if (page < 1) page = 1;
        if (size < 1 || size > 100) size = 20;

        Pageable pageable = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        OffsetDateTime fromDate = parseDateParam(from, false, OffsetDateTime.of(1900, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC));
        OffsetDateTime toDate = parseDateParam(to, true, OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 999999999, ZoneOffset.UTC));
        String effectiveAdminName = (adminNameFilter != null && !adminNameFilter.isBlank()) ? adminNameFilter : adminName;

        Page<ChangeLog> result = adminChangeLogService.getChangeLogs(
                entity, entityId, adminIdFilter, effectiveAdminName, fromDate, toDate, authorizationHeader, pageable);

        PageData<ChangeLog> pageData = PageData.from(result);

        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký thay đổi thành công", pageData));
    }

    private OffsetDateTime parseDateParam(String raw, boolean endOfDay, OffsetDateTime fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        try {
            return OffsetDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                LocalDate date = LocalDate.parse(trimmed);
                return endOfDay
                        ? date.atTime(LocalTime.MAX).atOffset(ZoneOffset.UTC)
                        : date.atStartOfDay().atOffset(ZoneOffset.UTC);
            } catch (DateTimeParseException ex) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                        "Định dạng ngày không hợp lệ: " + trimmed);
            }
        }
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được xem nhật ký thay đổi");
        }
    }
}
