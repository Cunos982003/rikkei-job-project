package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.MarkReadByContextRequest;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationSseService notificationSseService;

    @Value("${app.internal-service-token:}")
    private String internalServiceToken;

    private String resolveUserId(Authentication authentication) {
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getName() != null
                && !authentication.getName().isBlank()
                && !"anonymousUser".equalsIgnoreCase(authentication.getName())) {
            return authentication.getName().trim();
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực người dùng");
    }

    @Operation(summary = "Lấy thông báo của tôi")
    @GetMapping({"", "/me"})
    public ResponseEntity<ApiResponse<PageResponse<NotificationDto>>> getMyNotifications(
            Authentication authentication,
            @RequestParam(value = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {

        String effectiveUserId = resolveUserId(authentication);
        PageResponse<NotificationDto> result = notificationService.getMyNotifications(effectiveUserId, unreadOnly, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo thành công", result));
    }

    @Operation(summary = "Lấy chưa đọc số lượng")
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUnreadCount(Authentication authentication) {

        String effectiveUserId = resolveUserId(authentication);
        Map<String, Object> countData = notificationService.getUnreadCount(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Lấy số lượng thông báo chưa đọc thành công", countData));
    }

    @Operation(summary = "Phát trực tiếp thông báo")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamNotifications(Authentication authentication) {
        String effectiveUserId = resolveUserId(authentication);
        return notificationSseService.subscribe(effectiveUserId);
    }

    @Operation(summary = "Đánh dấu as đã đọc")
    @PutMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationDto>> markAsRead(
            Authentication authentication,
            @PathVariable UUID id) {

        String effectiveUserId = resolveUserId(authentication);
        NotificationDto updated = notificationService.markAsRead(effectiveUserId, id);
        return ResponseEntity.ok(ApiResponse.success("Đánh dấu thông báo đã đọc thành công", updated));
    }

    @Operation(summary = "Đánh dấu tất cả as đã đọc")
    @PutMapping("/read-all")
    public ResponseEntity<ApiResponse<Map<String, Object>>> markAllAsRead(Authentication authentication) {

        String effectiveUserId = resolveUserId(authentication);
        Map<String, Object> result = notificationService.markAllAsRead(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Đánh dấu tất cả thông báo đã đọc thành công", result));
    }

    @Operation(summary = "Đánh dấu as đã đọc theo context")
    @PutMapping("/read-by-context")
    public ResponseEntity<ApiResponse<Map<String, Object>>> markAsReadByContext(
            Authentication authentication,
            @Valid @RequestBody(required = false) MarkReadByContextRequest request) {

        String effectiveUserId = resolveUserId(authentication);
        String path = request != null ? request.path() : null;
        String search = request != null ? request.search() : null;
        Map<String, Object> result = notificationService.markReadByContext(effectiveUserId, path, search);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trạng thái đã đọc theo trang thành công", result));
    }

    @Operation(summary = "Xóa thông báo")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteNotification(
            Authentication authentication,
            @PathVariable UUID id) {

        String effectiveUserId = resolveUserId(authentication);
        notificationService.deleteNotification(effectiveUserId, id);
        return ResponseEntity.ok(ApiResponse.success("Xóa thông báo thành công", null));
    }

    @Operation(summary = "Tạo mới thông báo (nội bộ)")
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
