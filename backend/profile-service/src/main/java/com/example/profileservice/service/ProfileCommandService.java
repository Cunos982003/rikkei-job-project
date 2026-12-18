package com.example.profileservice.service;

import com.example.profileservice.common.domain.UserId;
import com.example.profileservice.dto.LmsStudentDto;
import com.example.profileservice.dto.UpdateProfileRequest;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Application service for profile command operations (create, update).
 * Extracted from ProfileService as part of service decomposition (Task 4.1).
 */
@Service
@RequiredArgsConstructor
public class ProfileCommandService {

    private final CandidateProfileRepository profileRepo;
    private final LmsProfileService lmsProfileService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.JobMatchStaleClient jobMatchStaleClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.AssessmentServiceClient assessmentServiceClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MinioFileUploadService minioFileUploadService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.ProfileNotificationClient notificationClient;

    @org.springframework.beans.factory.annotation.Value("${app.upload.dir:uploads}")
    private String uploadDir = "uploads";

    @org.springframework.beans.factory.annotation.Value("${app.integrations.audit-service-url:${AUDIT_SERVICE_URL:http://localhost:8088}}")
    private String auditServiceUrl = "http://localhost:8088";

    @org.springframework.beans.factory.annotation.Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken = "";

    @Transactional
    public CandidateProfile getOrCreateProfile(UUID userId) {
        return profileRepo.findByUserId(userId)
                .orElseGet(() -> createProfileWithFallback(userId));
    }

    @Transactional
    public CandidateProfile getOrCreateProfile(UserId userId) {
        return getOrCreateProfile(userId.value());
    }

    /**
     * Create profile with fallback to minimal profile if LMS is unavailable or returns 404.
     * LMS call is outside transaction to avoid holding DB connections during external calls.
     */
    private CandidateProfile createProfileWithFallback(UUID userId) {
        // Try to fetch from LMS first (outside transaction)
        LmsStudentDto lmsStudent = lmsProfileService.fetchStudent(userId);

        CandidateProfile profile;
        if (lmsStudent != null) {
            profile = CandidateProfile.builder()
                    .userId(userId)
                    .fullName(lmsStudent.getFullName())
                    .email(lmsStudent.getEmail())
                    .program(lmsStudent.getProgram())
                    .classCode(lmsStudent.getClassCode())
                    .courseName(lmsStudent.getCourseName())
                    .build();
        } else {
            // Fallback: create minimal profile with just userId
            // This allows candidate to proceed even if LMS is down or user not in LMS yet
            profile = lmsProfileService.createMinimalProfile(UserId.of(userId));
        }

        return profileRepo.save(profile);
    }

    @Transactional
    public CandidateProfile updateProfile(UUID userId, UpdateProfileRequest update) {
        CandidateProfile existing = profileRepo.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Profile not found for userId: " + userId));

        // Only candidate-owned fields are writable here, and a null field means "leave as is".
        // fullName, email, program, classCode and courseName are LMS-sourced and stay immutable.
        // visibility is deliberately absent: it only changes through the review workflow.
        if (update.getDob() != null) existing.setDob(update.getDob());
        if (update.getGender() != null) existing.setGender(update.getGender());
        if (update.getPhone() != null) existing.setPhone(update.getPhone());
        if (update.getAddress() != null) existing.setAddress(update.getAddress());
        if (update.getAvatarUrl() != null) existing.setAvatarUrl(update.getAvatarUrl());
        if (update.getHeadline() != null) existing.setHeadline(update.getHeadline());
        if (update.getSummary() != null) existing.setSummary(update.getSummary());

        return profileRepo.save(existing);
    }

    @Transactional
    public CandidateProfile updateProfile(UserId userId, UpdateProfileRequest update) {
        return updateProfile(userId.value(), update);
    }

    @Transactional
    public void eraseProfile(UUID userId) {
        java.util.List<String> fileUrls = new java.util.ArrayList<>();
        profileRepo.findByUserId(userId).ifPresent(p -> {
            if (p.getAvatarUrl() != null && !p.getAvatarUrl().isBlank()) {
                fileUrls.add(p.getAvatarUrl());
            }
        });
        if (jdbcTemplate != null) {
            try {
                fileUrls.addAll(jdbcTemplate.queryForList("SELECT pdf_url FROM cvs WHERE user_id = ? AND pdf_url IS NOT NULL", String.class, userId));
                fileUrls.addAll(jdbcTemplate.queryForList(
                        "SELECT m.url FROM portfolio_media m JOIN portfolio_projects p ON p.id = m.project_id WHERE p.user_id = ? AND m.url IS NOT NULL",
                        String.class, userId));
                fileUrls.addAll(jdbcTemplate.queryForList("SELECT file_url FROM certificates WHERE user_id = ? AND file_url IS NOT NULL", String.class, userId));
            } catch (Exception ignored) {}

            jdbcTemplate.update("DELETE FROM cv_sections WHERE cv_id IN (SELECT id FROM cvs WHERE user_id = ?)", userId);
            jdbcTemplate.update("DELETE FROM cvs WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM portfolio_media WHERE project_id IN (SELECT id FROM portfolio_projects WHERE user_id = ?)", userId);
            jdbcTemplate.update("DELETE FROM portfolio_projects WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM certificates WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM educations WHERE user_id = ?", userId);
        }
        profileRepo.findByUserId(userId).ifPresent(profileRepo::delete);

        Runnable afterCommitSideEffects = () -> {
            deleteStoredFilesBestEffort(fileUrls);
            if (assessmentServiceClient != null) {
                assessmentServiceClient.eraseUserAssessmentData(userId);
            }
            if (jobMatchStaleClient != null) {
                jobMatchStaleClient.markStaleForUser(userId);
            }
            emitErasureAuditBestEffort(userId);
            if (notificationClient != null) {
                long minuteBucket = java.time.Instant.now().getEpochSecond() / 60L;
                notificationClient.sendNotification(
                        userId,
                        "CANDIDATE",
                        "ACCOUNT_SECURITY",
                        "Xác nhận xóa dữ liệu hồ sơ cá nhân",
                        "Yêu cầu xóa dữ liệu hồ sơ cá nhân (CV, Portfolio, chứng chỉ và dữ liệu đánh giá liên quan) của bạn đã được xử lý hoàn tất.",
                        "/candidate/profile",
                        java.util.Map.of("kind", "GDPR_PROFILE_ERASURE"),
                        "gdpr-erasure:" + userId + ":" + minuteBucket);
            }
        };
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            afterCommitSideEffects.run();
                        }
                    });
        } else {
            afterCommitSideEffects.run();
        }
    }

    private void deleteStoredFilesBestEffort(java.util.List<String> fileUrls) {
        if (fileUrls == null || fileUrls.isEmpty()) {
            return;
        }
        java.nio.file.Path baseDir = java.nio.file.Paths.get(uploadDir != null && !uploadDir.isBlank() ? uploadDir : "uploads")
                .toAbsolutePath().normalize();
        for (String url : fileUrls) {
            if (url == null || url.isBlank()) {
                continue;
            }
            String trimmed = url.trim();
            try {
                if (trimmed.startsWith("/api/v1/files/minio/")) {
                    String storedName = trimmed.substring("/api/v1/files/minio/".length());
                    if (!storedName.contains("..") && minioFileUploadService != null) {
                        minioFileUploadService.delete(storedName);
                    }
                } else if (trimmed.startsWith("/api/v1/files/") || trimmed.startsWith("/files/")) {
                    String storedName = trimmed.startsWith("/api/v1/files/")
                            ? trimmed.substring("/api/v1/files/".length())
                            : trimmed.substring("/files/".length());
                    if (!storedName.contains("..") && !storedName.contains("/")) {
                        java.nio.file.Path target = baseDir.resolve(storedName).normalize();
                        if (target.startsWith(baseDir)) {
                            java.nio.file.Files.deleteIfExists(target);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Best-effort physical file cleanup during erasure
            }
        }
    }

    private void emitErasureAuditBestEffort(UUID userId) {
        if (auditServiceUrl == null || auditServiceUrl.isBlank()) {
            return;
        }
        try {
            var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(1500);
            factory.setReadTimeout(2500);
            org.springframework.web.client.RestClient client = org.springframework.web.client.RestClient.builder()
                    .baseUrl(auditServiceUrl)
                    .requestFactory(factory)
                    .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                    .build();
            java.util.Map<String, Object> payload = java.util.Map.of(
                    "actorId", userId.toString(),
                    "actorRole", "CANDIDATE",
                    "action", "PROFILE_ERASURE",
                    "entityType", "CANDIDATE_PROFILE",
                    "entityId", userId.toString(),
                    "detailJson", "{\"reason\":\"User requested right to erasure\"}"
            );
            var spec = client.post().uri("/events").contentType(org.springframework.http.MediaType.APPLICATION_JSON);
            if (internalServiceToken != null && !internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken.trim());
            }
            spec.body(payload).retrieve().toBodilessEntity();
        } catch (Exception ignored) {
            // Best-effort audit logging
        }
    }
}