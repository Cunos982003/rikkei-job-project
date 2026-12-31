package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.common.PageResponse;
import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.MarkReadByContextRequest;
import com.example.notificationservice.dto.NotificationDto;
import com.example.notificationservice.service.NotificationService;
import com.example.notificationservice.service.NotificationSseService;
import jakarta.servlet.http.HttpServletResponse;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        notificationSseService.touchPresence(effectiveUserId);
        PageResponse<NotificationDto> result = notificationService.getMyNotifications(effectiveUserId, unreadOnly, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo thành công", result));
    }

    @Operation(summary = "Lấy chưa đọc số lượng")
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUnreadCount(Authentication authentication) {

        String effectiveUserId = resolveUserId(authentication);
        notificationSseService.touchPresence(effectiveUserId);
        Map<String, Object> countData = notificationService.getUnreadCount(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Lấy số lượng thông báo chưa đọc thành công", countData));
    }

    @Operation(summary = "Ghi nhận trạng thái đang hoạt động của người dùng")
    @PostMapping("/presence/ping")
    public ResponseEntity<ApiResponse<Map<String, Object>>> pingPresence(Authentication authentication) {
        String effectiveUserId = resolveUserId(authentication);
        notificationSseService.touchPresence(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật trạng thái trực tuyến", Map.of("online", true)));
    }

    @Operation(summary = "Đánh dấu ngoại tuyến khi đăng xuất")
    @PostMapping("/presence/offline")
    public ResponseEntity<ApiResponse<Map<String, Object>>> markOffline(Authentication authentication) {
        String effectiveUserId = resolveUserId(authentication);
        notificationSseService.markOffline(effectiveUserId);
        return ResponseEntity.ok(ApiResponse.success("Đã chuyển trạng thái ngoại tuyến", Map.of("online", false)));
    }

    @Operation(summary = "Phát trực tiếp thông báo")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamNotifications(Authentication authentication, HttpServletResponse response) {
        String effectiveUserId = resolveUserId(authentication);
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache, no-transform");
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

    @Operation(summary = "Tạo mới hàng loạt thông báo (nội bộ)")
    @PostMapping("/internal/send-batch")
    public ResponseEntity<ApiResponse<List<NotificationDto>>> createNotificationsBatch(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestBody(required = false) List<@Valid CreateNotificationRequest> requests) {
        if (serviceToken == null || serviceToken.isBlank()
                || internalServiceToken == null || internalServiceToken.isBlank()
                || !MessageDigest.isEqual(
                        serviceToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }
        if (requests == null || requests.isEmpty()) {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.created("Tạo thông báo hàng loạt thành công", List.of()));
        }
        if (requests.size() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tối đa 200 thông báo mỗi batch");
        }
        List<NotificationDto> created = notificationService.createNotificationsBatch(requests);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo thông báo hàng loạt thành công", created));
    }

    @Operation(summary = "Kiểm tra danh sách tài khoản đang trực tuyến (nội bộ)")
    @PostMapping("/internal/online-users")
    public ResponseEntity<ApiResponse<Set<String>>> checkOnlineUsers(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestBody(required = false) Map<String, List<String>> request) {
        if (serviceToken == null || serviceToken.isBlank()
                || internalServiceToken == null || internalServiceToken.isBlank()
                || !MessageDigest.isEqual(
                        serviceToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal service token");
        }
        List<String> userIds = request != null ? request.get("userIds") : List.of();
        return ResponseEntity.ok(ApiResponse.success(
                "Kiểm tra trạng thái trực tuyến thành công",
                notificationSseService.filterOnlineUsers(userIds)));
    }
}
