package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateSystemAnnouncementRequest;
import com.example.notificationservice.dto.PreviewRecipientsResponse;
import com.example.notificationservice.dto.SystemAnnouncementDto;
import com.example.notificationservice.service.SystemAnnouncementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping({"/api/v1/admin/announcements", "/admin/announcements"})
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAnnouncementController {

    private final SystemAnnouncementService announcementService;

    @Operation(summary = "Tạo mới thông báo hệ thống")
    @PostMapping
    public ResponseEntity<ApiResponse<SystemAnnouncementDto>> createAnnouncement(
            @Valid @RequestBody CreateSystemAnnouncementRequest request,
            Authentication authentication) {

        UUID createdBy = resolveActorId(authentication);
        SystemAnnouncementDto created = announcementService.createAnnouncement(request, createdBy);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo thông báo hệ thống thành công", created));
    }

    @Operation(summary = "Lấy tất cả thông báo hệ thống")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<SystemAnnouncementDto>>> getAllAnnouncements(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<SystemAnnouncementDto> result = announcementService.getAllAnnouncements(pageable);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo thành công", PageResponse.from(result)));
    }

    @Operation(summary = "Lấy thông báo hệ thống của tôi")
    @GetMapping("/my")
    public ResponseEntity<ApiResponse<PageResponse<SystemAnnouncementDto>>> getMyAnnouncements(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {

        UUID createdBy = resolveActorId(authentication);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<SystemAnnouncementDto> result = announcementService.getAnnouncementsByCreator(createdBy, pageable);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo của tôi thành công", PageResponse.from(result)));
    }

    @Operation(summary = "Xem trước recipients theo vai trò")
    @GetMapping("/preview-recipients")
    public ResponseEntity<ApiResponse<PreviewRecipientsResponse>> previewRecipientsByRoles(
            @RequestParam(value = "roles", required = false, defaultValue = "") String roles) {
        PreviewRecipientsResponse preview = announcementService.previewRecipients(roles);
        return ResponseEntity.ok(ApiResponse.success("Xem trước người nhận thành công", preview));
    }

    @Operation(summary = "Lấy thông báo hệ thống theo ID")
    @GetMapping("/{id:[0-9a-fA-F-]{36}}")
    public ResponseEntity<ApiResponse<SystemAnnouncementDto>> getAnnouncementById(@PathVariable UUID id) {
        return announcementService.getAnnouncementById(id)
                .map(dto -> ResponseEntity.ok(ApiResponse.success("Lấy thông báo thành công", dto)))
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo: " + id)));
    }

    @Operation(summary = "Xem trước recipients")
    @GetMapping("/{id:[0-9a-fA-F-]{36}}/preview-recipients")
    public ResponseEntity<ApiResponse<PreviewRecipientsResponse>> previewRecipients(
            @PathVariable UUID id) {

        return announcementService.getAnnouncementById(id)
                .map(announcement -> {
                    PreviewRecipientsResponse preview = announcementService.previewRecipients(announcement.targetRoles());
                    return ResponseEntity.ok(ApiResponse.success("Xem trước người nhận thành công", preview));
                })
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo: " + id)));
    }

    @Operation(summary = "Gửi thông báo hệ thống")
    @PostMapping("/{id:[0-9a-fA-F-]{36}}/send")
    public ResponseEntity<ApiResponse<SystemAnnouncementDto>> sendAnnouncement(
            @PathVariable UUID id,
            Authentication authentication) {

        UUID actorId = resolveActorId(authentication);
        SystemAnnouncementDto sent = announcementService.sendAnnouncement(id, actorId);
        return ResponseEntity.ok(ApiResponse.success("Đã bắt đầu gửi thông báo hệ thống", sent));
    }

    @Operation(summary = "Gửi lại thông báo hệ thống thất bại hoặc bị treo")
    @PostMapping("/{id:[0-9a-fA-F-]{36}}/retry")
    public ResponseEntity<ApiResponse<SystemAnnouncementDto>> retryAnnouncement(
            @PathVariable UUID id,
            Authentication authentication) {

        UUID actorId = resolveActorId(authentication);
        SystemAnnouncementDto retried = announcementService.retryAnnouncement(id, actorId);
        return ResponseEntity.ok(ApiResponse.success("Đã khởi động gửi lại thông báo hệ thống", retried));
    }

    private UUID resolveActorId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(authentication.getName().trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
