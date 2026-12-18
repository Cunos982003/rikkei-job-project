package com.example.profileservice.controller;

import com.example.profileservice.client.ProfileNotificationClient;
import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminProfileEvidenceController {

    private final CandidateProfileRepository candidateProfileRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.ProfileAuditClient profileAuditClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ProfileNotificationClient notificationClient;

    // ========== PROFILE UPDATE ==========

    public record ProfileUpdateRequest(
            @NotBlank String reason,
            String fullName,
            String dob,
            String gender,
            String phone,
            String email,
            String address,
            String headline,
            String summary
    ) {}

    @Operation(summary = "Cập nhật hồ sơ năng lực")
    @PutMapping("/profiles/{userId}")
    @Transactional
    public ResponseEntity<ApiResponse<CandidateProfile>> updateProfile(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID userId,
            @Valid @RequestBody ProfileUpdateRequest request) {

        requireAdmin(adminId, role);

        CandidateProfile profile = candidateProfileRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ ứng viên"));

        validateReason(request.reason);

        // Track changes for logging
        StringBuilder oldValues = new StringBuilder();
        StringBuilder newValues = new StringBuilder();

        if (request.fullName != null && !request.fullName.equals(profile.getFullName())) {
            appendChange(oldValues, newValues, "fullName", profile.getFullName(), request.fullName);
            profile.setFullName(request.fullName);
        }
        if (request.dob != null && !request.dob.equals(profile.getDob() != null ? profile.getDob().toString() : null)) {
            appendChange(oldValues, newValues, "dob", profile.getDob(), request.dob);
            profile.setDob(request.dob != null ? java.time.LocalDate.parse(request.dob) : null);
        }
        if (request.gender != null && !request.gender.equals(profile.getGender())) {
            appendChange(oldValues, newValues, "gender", profile.getGender(), request.gender);
            profile.setGender(request.gender);
        }
        if (request.phone != null && !request.phone.equals(profile.getPhone())) {
            appendChange(oldValues, newValues, "phone", profile.getPhone(), request.phone);
            profile.setPhone(request.phone);
        }
        if (request.email != null && !request.email.equals(profile.getEmail())) {
            appendChange(oldValues, newValues, "email", profile.getEmail(), request.email);
            profile.setEmail(request.email);
        }
        if (request.address != null && !request.address.equals(profile.getAddress())) {
            appendChange(oldValues, newValues, "address", profile.getAddress(), request.address);
            profile.setAddress(request.address);
        }
        if (request.headline != null && !request.headline.equals(profile.getHeadline())) {
            appendChange(oldValues, newValues, "headline", profile.getHeadline(), request.headline);
            profile.setHeadline(request.headline);
        }
        if (request.summary != null && !request.summary.equals(profile.getSummary())) {
            appendChange(oldValues, newValues, "summary", profile.getSummary(), request.summary);
            profile.setSummary(request.summary);
        }

        if (oldValues.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không có thay đổi nào");
        }

        CandidateProfile saved = candidateProfileRepository.save(profile);

        log.info("Admin {} updated profile {} (reason={}): {} -> {}",
                adminId, userId, request.reason, oldValues, newValues);

        String oldStr = oldValues.toString();
        String newStr = newValues.toString();
        String reason = request.reason();
        Runnable emitAudit = () -> {
            emitProfileUpdateAuditBestEffort(adminId, userId, reason, oldStr, newStr);
            if (notificationClient != null && userId != null) {
                notificationClient.sendNotification(
                        userId,
                        "CANDIDATE",
                        "PROFILE_REVIEWED",
                        "Quản trị viên đã cập nhật thông tin hồ sơ của bạn",
                        "Quản trị viên vừa điều chỉnh thông tin hồ sơ của bạn. Lý do: " + reason.trim(),
                        "/candidate/profile",
                        java.util.Map.of("kind", "ADMIN_PROFILE_UPDATED", "userId", userId.toString()),
                        null);
            }
        };
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            emitAudit.run();
                        }
                    });
        } else {
            emitAudit.run();
        }

        return ResponseEntity.ok(ApiResponse.success("Cập nhật hồ sơ thành công", saved));
    }

    private void emitProfileUpdateAuditBestEffort(UUID adminId, UUID userId, String reason, String beforeVal, String afterVal) {
        if (profileAuditClient == null) {
            return;
        }
        profileAuditClient.emitProfileEvent(
                "ADMIN",
                adminId,
                "ADMIN_UPDATE_PROFILE",
                "CANDIDATE_PROFILE",
                userId,
                java.util.Map.of(
                        "reason", reason != null ? reason : "",
                        "before", beforeVal != null ? beforeVal : "",
                        "after", afterVal != null ? afterVal : ""
                )
        );
    }

    // ========== HELPERS ==========

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }

        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được thực hiện thao tác này");
        }
    }

    private void validateReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do là bắt buộc");
        }
        if (reason.trim().length() < 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do phải có ít nhất 5 ký tự");
        }
        if (reason.trim().length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do không được vượt quá 1000 ký tự");
        }
    }

    private void appendChange(StringBuilder oldValues, StringBuilder newValues, String field, Object oldVal, Object newVal) {
        if (oldValues.length() > 0) {
            oldValues.append("; ");
            newValues.append("; ");
        }
        oldValues.append(field).append("=").append(oldVal != null ? oldVal : "null");
        newValues.append(field).append("=").append(newVal != null ? newVal : "null");
    }
}