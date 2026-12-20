package com.example.auditservice.controller;

import com.example.auditservice.client.AuthUserClient;
import com.example.auditservice.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Audit records are immutable by DB trigger (legal retention); erasure evicts cached
 * actor PII so future lookups resolve to the anonymized identity in auth-service.
 */
@RestController
@RequestMapping("/api/v1/audit/internal")
public class InternalAuditErasureController {

    private final AuthUserClient authUserClient;

    public InternalAuditErasureController(@Autowired(required = false) AuthUserClient authUserClient) {
        this.authUserClient = authUserClient;
    }

    @Operation(summary = "Xóa cache danh tính kiểm toán theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    public ResponseEntity<ApiResponse<Void>> eraseUserAuditCache(@PathVariable UUID userId) {
        if (authUserClient != null) {
            authUserClient.evictUser(userId);
        }
        return ResponseEntity.ok(ApiResponse.success("Đã xóa cache danh tính kiểm toán của người dùng", null));
    }
}
