package com.example.profileservice.service;

import com.example.profileservice.common.domain.UserId;
import com.example.profileservice.dto.LmsStudentDto;
import com.example.profileservice.dto.UpdateProfileRequest;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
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
    private com.example.profileservice.client.EvidenceServiceClient evidenceServiceClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MinioFileUploadService minioFileUploadService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.ProfileAuditClient profileAuditClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.ProfileNotificationClient notificationClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.profileservice.client.GdprErasureClient gdprErasureClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FileOwnershipService fileOwnershipService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GdprErasureOutboxService gdprErasureOutboxService;

    @org.springframework.beans.factory.annotation.Value("${app.upload.dir:uploads}")
    private String uploadDir = "uploads";

    public CandidateProfile getOrCreateProfile(UUID userId) {
        Optional<CandidateProfile> existing = profileRepo.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        return createProfileWithFallback(userId);
    }

    public CandidateProfile getOrCreateProfile(UserId userId) {
        return getOrCreateProfile(userId.value());
    }

    /**
     * Create profile with fallback to minimal profile if LMS is unavailable or returns 404.
     * LMS call is outside transaction to avoid holding DB connections during external calls.
     */
    private CandidateProfile createProfileWithFallback(UUID userId) {
        // M2-10: Gọi LMS HTTP bên ngoài transaction DB để không giữ kết nối Hikari trong lúc chờ HTTP
        LmsStudentDto lmsStudent = lmsProfileService.fetchStudent(userId);

        java.util.function.Supplier<CandidateProfile> persistFn = () -> {
            Optional<CandidateProfile> raceWinner = profileRepo.findByUserId(userId);
            if (raceWinner.isPresent()) {
                return raceWinner.get();
            }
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
        };

        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> persistFn.get());
        }
        return persistFn.get();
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
        if (update.getAvatarUrl() != null) {
            if (fileOwnershipService != null) {
                fileOwnershipService.assertCanReferenceFileUrl(userId, update.getAvatarUrl());
            }
            existing.setAvatarUrl(update.getAvatarUrl());
        }
        if (update.getHeadline() != null) existing.setHeadline(update.getHeadline());
        if (update.getSummary() != null) existing.setSummary(update.getSummary());

        return profileRepo.save(existing);
    }

    @Transactional
    public CandidateProfile updateProfile(UserId userId, UpdateProfileRequest update) {
        return updateProfile(userId.value(), update);
    }

    public void eraseProfile(UUID userId) {
        // 1. Revoke auth session first (outside DB transaction) so concurrent requests cannot recreate the profile
        java.util.List<String> failedServices = new java.util.ArrayList<>();
        if (gdprErasureClient != null && !gdprErasureClient.eraseAuthAccount(userId)) {
            failedServices.add("auth-service");
        }

        // 2. Collect file URLs and erase all profile-db tables + enqueue GDPR outbox in one atomic local TX
        java.util.List<String> fileUrls = new java.util.ArrayList<>();
        Runnable dbErasure = () -> {
            profileRepo.findByUserId(userId).ifPresent(p -> {
                if (p.getAvatarUrl() != null && !p.getAvatarUrl().isBlank()) {
                    fileUrls.add(p.getAvatarUrl());
                }
            });
            if (jdbcTemplate != null) {
                collectFileUrlsQuietly(fileUrls, "SELECT pdf_url FROM cvs WHERE user_id = ? AND pdf_url IS NOT NULL", userId);
                collectFileUrlsQuietly(fileUrls,
                        "SELECT m.url FROM portfolio_media m JOIN portfolio_projects p ON p.id = m.project_id WHERE p.user_id = ? AND m.url IS NOT NULL",
                        userId);
                collectFileUrlsQuietly(fileUrls, "SELECT file_url FROM certificates WHERE user_id = ? AND file_url IS NOT NULL", userId);
                collectFileUrlsQuietly(fileUrls, "SELECT storage_path FROM files WHERE user_id = ? AND storage_path IS NOT NULL", userId);

                executeErasureSql("DELETE FROM cv_sections WHERE cv_id IN (SELECT id FROM cvs WHERE user_id = ?)", userId);
                executeErasureSql("DELETE FROM cvs WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM portfolio_media WHERE project_id IN (SELECT id FROM portfolio_projects WHERE user_id = ?)", userId);
                executeErasureSql("DELETE FROM portfolio_projects WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM certificates WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM educations WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM internship_tasks WHERE internship_id IN (SELECT id FROM internships WHERE user_id = ?)", userId);
                executeErasureSql("DELETE FROM internships WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM manual_overrides WHERE record_id IN (SELECT id FROM external_records WHERE user_id = ?)", userId);
                executeErasureSql("DELETE FROM external_records WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM sync_runs WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM contact_requests WHERE user_id = ? OR hr_id = ?", userId, userId);
                executeErasureSql("DELETE FROM contact_access_logs WHERE user_id = ? OR hr_id = ?", userId, userId);
                executeErasureSql("DELETE FROM mentor_candidate_assignments WHERE candidate_user_id = ? OR mentor_id = ?", userId, userId);
                executeErasureSql("DELETE FROM profile_reviews WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM profile_edits WHERE user_id = ?", userId);
                executeErasureSql("DELETE FROM files WHERE user_id = ?", userId);
            }
            profileRepo.findByUserId(userId).ifPresent(profileRepo::delete);
            if (gdprErasureOutboxService != null && gdprErasureClient != null) {
                gdprErasureOutboxService.enqueueInitialJob(userId, gdprErasureClient.allDownstreamServiceNames());
            }
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> dbErasure.run());
        } else {
            dbErasure.run();
        }

        // 3. Post-commit side effects outside DB transaction (no notification sent to the erased user)
        deleteStoredFilesBestEffort(fileUrls);
        if (gdprErasureClient != null) {
            failedServices.addAll(gdprErasureClient.eraseAllDownstream(userId));
            if (gdprErasureOutboxService != null) {
                gdprErasureOutboxService.markOutcome(
                        userId,
                        failedServices,
                        failedServices.isEmpty() ? null : "Downstream failure: " + String.join(", ", failedServices));
            }
        } else {
            if (assessmentServiceClient != null) {
                assessmentServiceClient.eraseUserAssessmentData(userId);
            }
            if (evidenceServiceClient != null) {
                evidenceServiceClient.eraseUserEvidenceData(userId);
            }
        }
        if (jobMatchStaleClient != null) {
            jobMatchStaleClient.markStaleForUser(userId);
        }
        emitErasureAuditBestEffort(userId);
        if (!failedServices.isEmpty()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_GATEWAY,
                    "Xóa dữ liệu cục bộ đã xong và đã đưa vào hàng đợi tự đồng bộ lại GDPR tại: "
                            + String.join(", ", failedServices));
        }
    }

    private void collectFileUrlsQuietly(java.util.List<String> target, String sql, UUID userId) {
        try {
            target.addAll(jdbcTemplate.queryForList(sql, String.class, userId));
        } catch (org.springframework.jdbc.BadSqlGrammarException ignored) {
            // Bỏ qua trong môi trường H2 unit test không chạy Flyway đầy đủ
        }
    }

    private void executeErasureSql(String sql, Object... args) {
        try {
            jdbcTemplate.update(sql, args);
        } catch (org.springframework.jdbc.BadSqlGrammarException ex) {
            // Chỉ bỏ qua khi bảng không tồn tại ở H2 test (vd SQL-only tables); lỗi DB thật phải throw để rollback
            java.sql.SQLException sqlEx = ex.getSQLException();
            String sqlState = sqlEx != null ? sqlEx.getSQLState() : null;
            String causeMsg = ex.getMostSpecificCause() != null && ex.getMostSpecificCause().getMessage() != null
                    ? ex.getMostSpecificCause().getMessage().toLowerCase(java.util.Locale.ROOT)
                    : "";
            String rawMsg = ex.getMessage() != null ? ex.getMessage().toLowerCase(java.util.Locale.ROOT) : "";
            boolean missingTable = "42S02".equals(sqlState)
                    || "42P01".equals(sqlState)
                    || causeMsg.contains("not found")
                    || causeMsg.contains("does not exist")
                    || rawMsg.contains("not found")
                    || rawMsg.contains("does not exist");
            if (!missingTable) {
                throw ex;
            }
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
            if (fileOwnershipService != null && fileOwnershipService.isStillReferencedAfterErasure(trimmed)) {
                continue;
            }
            try {
                if (trimmed.startsWith("/api/v1/files/minio/") || trimmed.startsWith("minio/")) {
                    String storedName = trimmed.startsWith("/api/v1/files/minio/")
                            ? trimmed.substring("/api/v1/files/minio/".length())
                            : trimmed.substring("minio/".length());
                    if (!storedName.contains("..") && minioFileUploadService != null) {
                        minioFileUploadService.delete(storedName);
                    }
                } else {
                    String storedName;
                    if (trimmed.startsWith("/api/v1/files/")) {
                        storedName = trimmed.substring("/api/v1/files/".length());
                    } else if (trimmed.startsWith("/files/")) {
                        storedName = trimmed.substring("/files/".length());
                    } else if (!trimmed.contains("://") && !trimmed.startsWith("/")) {
                        storedName = trimmed;
                    } else {
                        storedName = null;
                    }
                    if (storedName != null && !storedName.contains("..") && !storedName.contains("/")) {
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
        if (profileAuditClient == null) {
            return;
        }
        profileAuditClient.emitProfileEvent(
                "USER",
                userId,
                "PROFILE_ERASURE",
                "CANDIDATE_PROFILE",
                userId,
                java.util.Map.of("reason", "User requested right to erasure")
        );
    }
}