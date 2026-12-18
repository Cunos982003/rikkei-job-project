package com.example.profileservice.service;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.PendingReviewDto;
import com.example.profileservice.dto.StaffEditSelfDeclaredRequest;
import com.example.profileservice.dto.StaffEditSelfDeclaredResponse;
import com.example.profileservice.dto.StaffPreviewProfileDto;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ProfileEdit;
import com.example.profileservice.entity.ProfileReview;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ProfileEditRepository;
import com.example.profileservice.repository.ProfileReviewRepository;
import com.example.profileservice.service.ContactAccessService;
import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AuthClient;
import com.example.profileservice.client.ProfileNotificationClient;
import com.example.profileservice.service.ProfileQueryService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Slf4j
@Service
public class VisibilityService {

    private final CandidateProfileRepository profileRepo;
    private final ProfileReviewRepository reviewRepo;
    private final ProfileEditRepository profileEditRepo;
    private final AssessmentServiceClient assessmentServiceClient;
    private final ProfileQueryService profileQueryService;
    private final ContactAccessService contactAccessService;
    private final MeterRegistry meterRegistry;

    @Autowired(required = false)
    private com.example.profileservice.client.JobMatchStaleClient jobMatchStaleClient;

    @Autowired(required = false)
    private ProfileNotificationClient notificationClient;

    @Autowired(required = false)
    private AuthClient authClient;

    @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken = "";

    public VisibilityService(
            CandidateProfileRepository profileRepo,
            ProfileReviewRepository reviewRepo,
            ProfileEditRepository profileEditRepo,
            AssessmentServiceClient assessmentServiceClient,
            ProfileQueryService profileQueryService,
            ContactAccessService contactAccessService) {
        this(profileRepo, reviewRepo, profileEditRepo, assessmentServiceClient, profileQueryService, contactAccessService, null);
    }

    @Autowired
    public VisibilityService(
            CandidateProfileRepository profileRepo,
            ProfileReviewRepository reviewRepo,
            ProfileEditRepository profileEditRepo,
            AssessmentServiceClient assessmentServiceClient,
            ProfileQueryService profileQueryService,
            ContactAccessService contactAccessService,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.profileRepo = profileRepo;
        this.reviewRepo = reviewRepo;
        this.profileEditRepo = profileEditRepo;
        this.assessmentServiceClient = assessmentServiceClient;
        this.profileQueryService = profileQueryService;
        this.contactAccessService = contactAccessService;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public void submitForReview(UUID userId, boolean consent) {
        CandidateProfile profile = requireProfileForUpdate(userId);
        profile.submitForReview(consent, userId);
        profileRepo.save(profile);
        String candidateLabel = resolveCandidateLabel(profile);
        notifyReviewersProfileSubmitted(userId, candidateLabel);
    }

    @Transactional
    public void approve(UUID userId, UUID actorId) {
        recordReview("approved", userId, actorId, () -> {
            CandidateProfile profile = requireProfileForUpdate(userId);
            profile.approve(actorId);
            profileRepo.save(profile);
        });
        notifyCandidateProfileReviewed(
                userId,
                true,
                "Hồ sơ của bạn đã được phê duyệt công khai",
                "Chúc mừng! Cán bộ vận hành đã phê duyệt hồ sơ của bạn. Nhà tuyển dụng hiện có thể tìm thấy và mời bạn ứng tuyển.",
                "profile-approved:" + userId + ":" + System.currentTimeMillis() / 1000);
    }

    @Transactional
    public void reject(UUID userId, UUID actorId, String reason) {
        recordReview("rejected", userId, actorId, () -> {
            CandidateProfile profile = requireProfileForUpdate(userId);
            profile.reject(actorId, reason);
            profileRepo.save(profile);
        });
        String reasonText = (reason != null && !reason.isBlank()) ? " Lý do: " + reason.trim() : "";
        notifyCandidateProfileReviewed(
                userId,
                false,
                "Hồ sơ của bạn cần chỉnh sửa (bị trả lại)",
                "Cán bộ vận hành đã trả lại hồ sơ chờ duyệt của bạn." + reasonText + " Vui lòng cập nhật và gửi duyệt lại.",
                "profile-rejected:" + userId + ":" + System.currentTimeMillis() / 1000);
    }

    private void recordReview(String result, UUID profileId, UUID staffUserId, Runnable action) {
        Timer.Sample sample = meterRegistry != null ? Timer.start(meterRegistry) : null;
        try {
            action.run();
            if (meterRegistry != null) {
                Counter.builder("profile_review_total")
                        .description("Tổng số lượt duyệt hồ sơ ứng viên")
                        .tag("result", result)
                        .register(meterRegistry)
                        .increment();
            }
            log.info("Profile reviewed [result={}, staffUserId={}, profileId={}]",
                    result, staffUserId, profileId);
        } finally {
            if (sample != null && meterRegistry != null) {
                sample.stop(Timer.builder("profile_review_seconds")
                        .description("Thời gian xử lý duyệt hồ sơ ứng viên")
                        .tag("result", result)
                        .publishPercentileHistogram(true)
                        .register(meterRegistry));
            }
        }
    }

    @Transactional
    public void withdraw(UUID userId) {
        CandidateProfile profile = requireProfileForUpdate(userId);
        profile.withdraw(userId);
        profileRepo.save(profile);
        if (jobMatchStaleClient != null) {
            jobMatchStaleClient.markStaleForUser(userId);
        }
    }

    @Transactional(readOnly = true)
    public List<ProfileReview> getReviewHistory(UUID userId) {
        requireProfile(userId); // verify profile exists
        return reviewRepo.findByUserIdOrderByCreatedAtDesc(userId);
    }

    /**
     * Danh sách hồ sơ theo trạng thái cho màn cán bộ, kèm thời điểm gửi duyệt gần nhất.
     * Hỗ trợ lọc theo từ khóa tìm kiếm (q), mã lớp (classCode).
     */
    @Transactional(readOnly = true)
    public Page<PendingReviewDto> listByStatus(Visibility status, String q, String classCode, Pageable pageable) {
        Page<CandidateProfile> page = profileRepo.findByVisibilityAndFilters(status, q, classCode, pageable);
        if (page.isEmpty()) {
            return page.map(profile -> toPendingReviewDto(profile, null, 0));
        }

        List<UUID> userIds = page.getContent().stream().map(CandidateProfile::getUserId).toList();
        Map<UUID, OffsetDateTime> submittedAt = reviewRepo
                .findByUserIdInAndActionOrderByCreatedAtDesc(userIds, ProfileReview.Action.SUBMIT)
                .stream()
                .collect(Collectors.toMap(
                        ProfileReview::getUserId,
                        ProfileReview::getCreatedAt,
                        (newer, older) -> newer));

        // Count rejections per user
        Map<UUID, Long> rejectionCounts = reviewRepo
                .findByUserIdInAndActionOrderByCreatedAtDesc(userIds, ProfileReview.Action.REJECT)
                .stream()
                .collect(Collectors.groupingBy(
                        ProfileReview::getUserId,
                        Collectors.counting()));

        return page.map(profile -> toPendingReviewDto(
                profile,
                submittedAt.get(profile.getUserId()),
                rejectionCounts.getOrDefault(profile.getUserId(), 0L).intValue()));
    }

    /**
     * Lấy preview hồ sơ đầy đủ cho staff xem (che email/phone theo UT-03).
     * @param userId candidate userId
     * @param staffCompanyId companyId of the staff viewing (for contact access check)
     */
    @Transactional(readOnly = true)
    public StaffPreviewProfileDto getPreviewProfile(UUID userId, UUID staffCompanyId) {
        // Count rejections
        long rejectionCount = reviewRepo.countByUserIdAndAction(userId, ProfileReview.Action.REJECT);

        // Get review history
        List<StaffPreviewProfileDto.ReviewHistoryDto> reviewHistory = reviewRepo
                .findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(r -> StaffPreviewProfileDto.ReviewHistoryDto.builder()
                        .id(r.getId())
                        .action(r.getAction().name())
                        .reason(r.getReason())
                        .actorId(r.getActorId())
                        .createdAt(r.getCreatedAt())
                        .build())
                .toList();

        // Delegate to ProfileQueryService
        return profileQueryService.getProfileForPreview(userId, staffCompanyId, rejectionCount, reviewHistory);
    }

    /**
     * Sửa phần tự khai (headline, summary, self_skills) bởi staff.
     * Ghi audit log vào profile_edits.
     */
    @Transactional
    public StaffEditSelfDeclaredResponse editSelfDeclared(UUID userId, UUID staffId, StaffEditSelfDeclaredRequest request) {
        CandidateProfile profile = requireProfileForUpdate(userId);

        String oldValue;
        String newValue = request.getValue();
        StaffEditSelfDeclaredRequest.Field field = request.getField();

        switch (field) {
            case HEADLINE -> {
                oldValue = profile.getHeadline();
                profile.setHeadline(newValue);
            }
            case SUMMARY -> {
                oldValue = profile.getSummary();
                profile.setSummary(newValue);
            }
            case SELF_SKILLS -> {
                oldValue = "[]";
                assessmentServiceClient.upsertSelfSkillsFromJson(userId, newValue);
            }
            default -> throw new IllegalArgumentException("Trường không được phép sửa: " + field);
        }

        profileRepo.save(profile);

        // Log to profile_edits
        ProfileEdit edit = ProfileEdit.builder()
                .userId(userId)
                .field(field.name())
                .oldValue(oldValue)
                .newValue(newValue)
                .reason(request.getReason())
                .staffId(staffId)
                .build();
        profileEditRepo.save(edit);

        String fieldLabel = switch (field) {
            case HEADLINE -> "Tiêu đề hồ sơ (Headline)";
            case SUMMARY -> "Giới thiệu bản thân (Summary)";
            case SELF_SKILLS -> "Kỹ năng tự khai";
        };
        String reasonNote = (request.getReason() != null && !request.getReason().isBlank())
                ? " Lý do: " + request.getReason().trim() : "";
        notifyCandidateProfileReviewed(
                userId,
                true,
                "Cán bộ vận hành đã cập nhật hồ sơ của bạn",
                "Cán bộ vận hành vừa cập nhật mục \"" + fieldLabel + "\" trong hồ sơ của bạn." + reasonNote,
                null);

        return StaffEditSelfDeclaredResponse.builder()
                .userId(userId)
                .field(field)
                .oldValue(oldValue)
                .newValue(newValue)
                .build();
    }

    private PendingReviewDto toPendingReviewDto(CandidateProfile profile, OffsetDateTime submittedAt, int rejectionCount) {
        return PendingReviewDto.builder()
                .userId(profile.getUserId())
                .fullName(profile.getFullName())
                .email(profile.getEmail())
                .headline(profile.getHeadline())
                .avatarUrl(profile.getAvatarUrl())
                .submittedAt(submittedAt)
                .classCode(profile.getClassCode())
                .rejectionCount(rejectionCount)
                .build();
    }

    private CandidateProfile requireProfile(UUID userId) {
        return profileRepo.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Profile not found for userId: " + userId));
    }

    private CandidateProfile requireProfileForUpdate(UUID userId) {
        return profileRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Profile not found for userId: " + userId));
    }

    private String resolveCandidateLabel(CandidateProfile profile) {
        if (profile == null) return "Một ứng viên";
        if (profile.getFullName() != null && !profile.getFullName().isBlank()) {
            return profile.getFullName().trim();
        }
        if (profile.getEmail() != null && !profile.getEmail().isBlank()) {
            return profile.getEmail().trim();
        }
        return "Một ứng viên";
    }

    private void runAfterCommitAsync(Runnable task) {
        Runnable launch = () -> CompletableFuture.runAsync(task);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    launch.run();
                }
            });
        } else {
            launch.run();
        }
    }

    private void notifyReviewersProfileSubmitted(UUID candidateUserId, String candidateLabel) {
        if (notificationClient == null || authClient == null || candidateUserId == null) return;
        runAfterCommitAsync(() -> {
            try {
                List<UUID> reviewerIds = authClient.listReviewerUserIds(internalServiceToken);
                if (reviewerIds == null || reviewerIds.isEmpty()) return;
                Map<String, String> meta = Map.of(
                        "kind", "PROFILE_SUBMITTED",
                        "candidateUserId", candidateUserId.toString());
                String actionUrl = "/staff/candidates/" + candidateUserId;
                for (UUID reviewerId : reviewerIds) {
                    if (reviewerId == null) continue;
                    notificationClient.sendNotification(
                            reviewerId,
                            "STAFF",
                            "PROFILE_SUBMITTED",
                            "Có hồ sơ ứng viên mới chờ duyệt",
                            candidateLabel + " vừa gửi yêu cầu duyệt công khai hồ sơ ứng viên.",
                            actionUrl,
                            meta,
                            null);
                }
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo PROFILE_SUBMITTED cho candidateUserId={}: {}", candidateUserId, ex.getMessage());
            }
        });
    }

    private void notifyCandidateProfileReviewed(
            UUID candidateUserId,
            boolean approved,
            String title,
            String body,
            String idempotencyKey) {
        if (notificationClient == null || candidateUserId == null) return;
        runAfterCommitAsync(() -> {
            try {
                notificationClient.sendNotification(
                        candidateUserId,
                        "CANDIDATE",
                        "PROFILE_REVIEWED",
                        title,
                        body,
                        "/candidate/profile",
                        Map.of("kind", approved ? "PROFILE_APPROVED" : "PROFILE_REJECTED", "userId", candidateUserId.toString()),
                        idempotencyKey);
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo PROFILE_REVIEWED cho candidateUserId={}: {}", candidateUserId, ex.getMessage());
            }
        });
    }
}