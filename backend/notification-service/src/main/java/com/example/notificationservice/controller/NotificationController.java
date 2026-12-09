package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.NotificationDto;
import com.example.notificationservice.service.NotificationService;
import com.example.notificationservice.service.NotificationSseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationSseService notificationSseService;

    @Value("${app.internal-service-token:}")
    private String internalServiceToken;

    private String resolveUserId(String headerUserId) {
        if (headerUserId != null && !headerUserId.isBlank()) {
            return headerUserId.trim();
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực người dùng");
    }

    @GetMapping({"", "/me"})
    public ResponseEntity<ApiResponse<PageResponse<NotificationDto>>> getMyNotifications(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestParam(value = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {

        String effectiveUserId = resolveUserId(userId);
        PageResponse<NotificationDto> result = notificationService.getMyNotifications(effectiveUserId, unreadOnly, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo thành công", result));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUnreadCount(
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        String effectiveUserId = resolveUserId(userId);
        Map<String, Object> countData = notificationService.getUnreadCount(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Lấy số lượng thông báo chưa đọc thành công", countData));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamNotifications(
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        String effectiveUserId = resolveUserId(userId);
        return notificationSseService.subscribe(effectiveUserId);
    }

    @PutMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationDto>> markAsRead(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @PathVariable UUID id) {

        String effectiveUserId = resolveUserId(userId);
        NotificationDto updated = notificationService.markAsRead(effectiveUserId, id);
        return ResponseEntity.ok(ApiResponse.success("Đánh dấu thông báo đã đọc thành công", updated));
    }

    @PutMapping("/read-all")
    public ResponseEntity<ApiResponse<Map<String, Object>>> markAllAsRead(
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        String effectiveUserId = resolveUserId(userId);
        Map<String, Object> result = notificationService.markAllAsRead(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Đánh dấu tất cả thông báo đã đọc thành công", result));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteNotification(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @PathVariable UUID id) {

        String effectiveUserId = resolveUserId(userId);
        notificationService.deleteNotification(effectiveUserId, id);
        return ResponseEntity.ok(ApiResponse.success("Xóa thông báo thành công", null));
    }

    @PostMapping("/internal/send")
    public ResponseEntity<ApiResponse<NotificationDto>> createNotification(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @Valid @RequestBody CreateNotificationRequest request) {
        if (serviceToken == null || serviceToken.isBlank()
                || internalServiceToken == null || internalServiceToken.isBlank()
                || !MessageDigest.isEqual(
                        serviceToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }

        NotificationDto created = notificationService.createNotification(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo thông báo thành công", created));
    }
}
