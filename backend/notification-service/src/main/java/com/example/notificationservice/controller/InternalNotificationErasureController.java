package com.example.notificationservice.controller;

import com.example.notificationservice.common.ApiResponse;
import com.example.notificationservice.service.NotificationSseService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications/internal")
@RequiredArgsConstructor
public class InternalNotificationErasureController {

    private final JdbcTemplate jdbcTemplate;
    private final NotificationSseService notificationSseService;

    @Operation(summary = "Xóa thông báo người dùng theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserNotifications(@PathVariable UUID userId) {
        jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId.toString());
        Runnable closeSse = () -> notificationSseService.closeUserConnections(userId.toString());
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            closeSse.run();
                        }
                    });
        } else {
            closeSse.run();
        }
        return ResponseEntity.ok(ApiResponse.success("Đã xóa dữ liệu thông báo của người dùng", null));
    }
}
