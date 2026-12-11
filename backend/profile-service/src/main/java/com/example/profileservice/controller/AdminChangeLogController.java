package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.api.PageData;
import com.example.profileservice.entity.ChangeLog;
import com.example.profileservice.service.AdminChangeLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/change-logs")
@RequiredArgsConstructor
public class AdminChangeLogController {

    private final AdminChangeLogService adminChangeLogService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageData<ChangeLog>>> getChangeLogs(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false) String entity,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID adminIdFilter,
            @RequestParam(required = false) String adminNameFilter,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {

        requireAdmin(adminId, role);

        if (page < 1) page = 1;
        if (size < 1 || size > 100) size = 20;

        Pageable pageable = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        // Use valid PostgreSQL timestamp ranges: 4713 BC to 294276 AD approximately
        // Use reasonable defaults: year 1900 for from, year 9999 for to
        OffsetDateTime fromDate = from != null ? OffsetDateTime.parse(from) : OffsetDateTime.of(1900, 1, 1, 0, 0, 0, 0, java.time.ZoneOffset.UTC);
        OffsetDateTime toDate = to != null ? OffsetDateTime.parse(to) : OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 999999999, java.time.ZoneOffset.UTC);

        Page<ChangeLog> result = adminChangeLogService.getChangeLogs(entity, entityId, adminIdFilter, adminNameFilter, fromDate, toDate, pageable);

        PageData<ChangeLog> pageData = PageData.from(result);

        return ResponseEntity.ok(ApiResponse.success("Lấy nhật ký thay đổi thành công", pageData));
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