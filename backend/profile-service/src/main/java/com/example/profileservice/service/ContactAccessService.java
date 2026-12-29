package com.example.profileservice.service;

import com.example.profileservice.client.AuthClient;
import com.example.profileservice.client.ProfileNotificationClient;
import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.ContactAccessLogDto;
import com.example.profileservice.entity.ContactAccessLog;
import com.example.profileservice.entity.ContactRequest;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ContactAccessLogRepository;
import com.example.profileservice.repository.ContactRequestRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
@Slf4j
public class ContactAccessService {

    private final ContactRequestRepository requestRepo;
    private final ContactAccessLogRepository logRepo;
    private final CandidateProfileRepository profileRepo;
    private final RestTemplate restTemplate;
    private final MeterRegistry meterRegistry;

    public ContactAccessService(
            ContactRequestRepository requestRepo,
            ContactAccessLogRepository logRepo,
            CandidateProfileRepository profileRepo,
            RestTemplate restTemplate) {
        this(requestRepo, logRepo, profileRepo, restTemplate, null);
    }

    @Autowired
    public ContactAccessService(
            ContactRequestRepository requestRepo,
            ContactAccessLogRepository logRepo,
            CandidateProfileRepository profileRepo,
            RestTemplate restTemplate,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.requestRepo = requestRepo;
        this.logRepo = logRepo;
        this.profileRepo = profileRepo;
        this.restTemplate = restTemplate;
        this.meterRegistry = meterRegistry;
    }

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    @Value("${RECRUITMENT_SERVICE_URL:http://recruitment-service:8086}")
    private String recruitmentServiceUrl;

    @Value("${app.integrations.job-service-url:${JOB_SERVICE_URL:http://job-service:8085}}")
    private String jobServiceUrl;

    @Autowired(required = false)
    private ProfileNotificationClient notificationClient;

    @Autowired(required = false)
    private AuthClient authClient;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    private UploadLimitSettingsClient settingsClient;

    @Autowired(required = false)
    private TransactionTemplate transactionTemplate;

    void setSettingsClient(UploadLimitSettingsClient settingsClient) {
        this.settingsClient = settingsClient;
    }

    // Static company name mapping from seed data
    private static final Map<UUID, String> COMPANY_NAMES = Map.of(
            UUID.fromString("11111111-1111-4111-8111-111111111111"), "Rikkeisoft",
            UUID.fromString("22222222-2222-4222-8222-222222222222"), "Rikkeisoft Digital Solutions",
            UUID.fromString("33333333-3333-4333-8333-333333333333"), "FPT Software",
            UUID.fromString("44444444-4444-4444-8444-444444444444"), "Viettel Solutions",
            UUID.fromString("55555555-5555-4555-8555-555555555555"), "VNG Corporation"
    );

    // Shared function - used by ALL APIs returning candidate info (no @Transactional across HTTP call)
    public boolean canSeeContact(UUID companyId, UUID userId) {
        return canSeeContact(companyId, null, userId);
    }

    public boolean canSeeContact(UUID companyId, UUID hrId, UUID userId) {
        return resolveAccessVia(companyId, hrId, userId).isPresent();
    }

    public boolean hasPendingRequest(UUID companyId, UUID hrId, UUID userId) {
        if (hrId == null || userId == null) {
            return false;
        }
        Long count = requestRepo.countPendingRequestForHr(hrId, userId);
        return count != null && count > 0;
    }

    /**
     * Xác định căn cứ hợp lệ giúp HR được xem PII của ứng viên:
     * ưu tiên APPLICATION (ứng viên đã ứng tuyển vào công ty), sau đó mới tới APPROVED_REQUEST
     * (chỉ áp dụng cho đúng tài khoản HR đã gửi yêu cầu và được ứng viên chấp thuận).
     */
    public Optional<ContactAccessLog.ViaType> resolveAccessVia(UUID companyId, UUID userId) {
        return resolveAccessVia(companyId, null, userId);
    }

    public Optional<ContactAccessLog.ViaType> resolveAccessVia(UUID companyId, UUID hrId, UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        if (companyId != null && hasApplication(companyId, userId)) {
            return Optional.of(ContactAccessLog.ViaType.APPLICATION);
        }
        if (hrId != null) {
            Long approvedCount = requestRepo.countApprovedRequestForHr(hrId, userId);
            if (approvedCount != null && approvedCount > 0) {
                return Optional.of(ContactAccessLog.ViaType.APPROVED_REQUEST);
            }
        }
        return Optional.empty();
    }

    /**
     * Batch alternative to canSeeContact to avoid 2*N HTTP+DB calls when listing candidates (X5-04).
     */
    public java.util.Set<UUID> resolveVisibleContactUserIds(UUID companyId, UUID hrId, java.util.Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return java.util.Set.of();
        }
        List<UUID> distinctIds = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<UUID> visible = new java.util.HashSet<>();
        for (int start = 0; start < distinctIds.size(); start += 500) {
            List<UUID> chunk = distinctIds.subList(start, Math.min(start + 500, distinctIds.size()));
            if (hrId != null) {
                List<UUID> approved = requestRepo.findApprovedUserIdsByHrAndUsers(hrId, chunk);
                if (approved != null) {
                    visible.addAll(approved);
                }
            }
            if (companyId != null) {
                List<UUID> remaining = chunk.stream().filter(id -> !visible.contains(id)).toList();
                if (!remaining.isEmpty()) {
                    visible.addAll(findApplicationsBatch(companyId, remaining));
                }
            }
        }
        return visible;
    }

    private java.util.Set<UUID> findApplicationsBatch(UUID companyId, List<UUID> userIds) {
        try {
            String baseUrl = recruitmentServiceUrl != null && !recruitmentServiceUrl.isBlank()
                    ? recruitmentServiceUrl.replaceAll("/+$", "")
                    : "http://recruitment-service:8086";
            String url = baseUrl + "/api/v1/recruitment/applications/check-batch";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                headers.set("X-Internal-Service-Token", internalServiceToken.trim());
            }
            Map<String, Object> body = Map.of("companyId", companyId, "userIds", userIds);
            ResponseEntity<List<UUID>> response = restTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    new HttpEntity<>(body, headers),
                    new org.springframework.core.ParameterizedTypeReference<>() {});
            List<UUID> matched = response.getBody();
            return matched != null ? new java.util.HashSet<>(matched) : java.util.Set.of();
        } catch (Exception e) {
            log.warn("Could not batch check application status: {}", e.getMessage());
            return java.util.Set.of();
        }
    }

    private boolean hasApplication(UUID companyId, UUID userId) {
        try {
            String baseUrl = recruitmentServiceUrl != null && !recruitmentServiceUrl.isBlank()
                    ? recruitmentServiceUrl.replaceAll("/+$", "")
                    : "http://recruitment-service:8086";
            String url = baseUrl + "/api/v1/recruitment/applications/check"
                    + "?companyId=" + companyId + "&userId=" + userId;
            HttpHeaders headers = new HttpHeaders();
            if (StringUtils.hasText(internalServiceToken)) {
                headers.set("X-Internal-Service-Token", internalServiceToken.trim());
            }
            ResponseEntity<Boolean> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(headers), Boolean.class);
            return Boolean.TRUE.equals(response.getBody());
        } catch (Exception e) {
            log.warn("Could not check application status: {}", e.getMessage());
            return false;
        }
    }

    public ContactRequest requestContactAccess(UUID companyId, UUID hrId, UUID userId, UUID jobId, String reason) {
        // Đọc cấu hình cooldown từ auth-service trước khi mở transaction DB
        int cooldownDays = settingsClient != null ? settingsClient.getContactRequestCooldownDays() : 1;
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> doCreateContactRequest(companyId, hrId, userId, jobId, reason, cooldownDays));
        }
        return doCreateContactRequest(companyId, hrId, userId, jobId, reason, cooldownDays);
    }

    private ContactRequest doCreateContactRequest(
            UUID companyId,
            UUID hrId,
            UUID userId,
            UUID jobId,
            String reason,
            int cooldownDays) {
        if (hrId == null) {
            throw new AccessDeniedException("Không xác định được tài khoản HR gửi yêu cầu");
        }
        // M2-09: Không cho phép gửi yêu cầu mở liên hệ với hồ sơ đang ở chế độ PRIVATE
        profileRepo.findByUserId(userId).ifPresent(profile -> {
            if (profile.getVisibility() == com.example.profileservice.common.domain.Visibility.PRIVATE) {
                throw new AccessDeniedException("Hồ sơ ứng viên đang ở chế độ riêng tư, không thể gửi yêu cầu mở liên hệ");
            }
        });
        // Chống gửi lặp cho chính cặp HR - ứng viên (kể cả khi đổi sang JD khác)
        Long approvedCount = requestRepo.countApprovedRequestForHr(hrId, userId);
        if (approvedCount != null && approvedCount > 0) {
            throw new IllegalStateException("Đã được duyệt mở liên hệ");
        }
        if (hasPendingRequest(companyId, hrId, userId)) {
            throw new IllegalStateException("Yêu cầu mở liên hệ đang chờ duyệt");
        }
        if (cooldownDays > 0) {
            Optional<ContactRequest> latestOpt = requestRepo.findTopByHrIdAndUserIdOrderByCreatedAtDesc(hrId, userId);
            if (latestOpt.isPresent()) {
                ContactRequest latest = latestOpt.get();
                OffsetDateTime ref = latest.getReviewedAt() != null ? latest.getReviewedAt() : latest.getCreatedAt();
                if (ref != null) {
                    OffsetDateTime cooldownUntil = ref.plusDays(cooldownDays);
                    OffsetDateTime now = OffsetDateTime.now();
                    if (now.isBefore(cooldownUntil)) {
                        throw new IllegalStateException(
                                "Bạn vừa gửi hoặc bị từ chối yêu cầu mở liên hệ ứng viên này. Vui lòng thử lại sau "
                                        + formatCooldownRemaining(Duration.between(now, cooldownUntil))
                                        + " (quy định chờ " + cooldownDays + " ngày/lần).");
                    }
                }
            }
        }

        ContactRequest request = ContactRequest.builder()
                .companyId(companyId)
                .hrId(hrId)
                .userId(userId)
                .jobId(jobId)
                .reason(reason)
                .status(ContactRequest.ContactRequestStatus.PENDING)
                .build();
        ContactRequest saved = requestRepo.save(request);
        notifyCandidateContactRequestSubmitted(saved);
        return saved;
    }

    @Transactional
    public ContactRequest approveRequestByCandidate(UUID requestId, UUID candidateId) {
        ContactRequest request = findOwnedPendingRequest(requestId, candidateId);
        request.setStatus(ContactRequest.ContactRequestStatus.APPROVED);
        request.setReviewedBy(candidateId);
        request.setReviewedAt(OffsetDateTime.now());
        ContactRequest saved = requestRepo.save(request);
        notifyContactRequestResolved(saved, true, null);
        return saved;
    }

    @Transactional
    public ContactRequest rejectRequestByCandidate(UUID requestId, UUID candidateId, String reason) {
        ContactRequest request = findOwnedPendingRequest(requestId, candidateId);
        request.setStatus(ContactRequest.ContactRequestStatus.REJECTED);
        request.setReviewedBy(candidateId);
        request.setReviewedAt(OffsetDateTime.now());
        if (StringUtils.hasText(reason)) {
            request.setRejectReason(reason.trim());
        }
        ContactRequest saved = requestRepo.save(request);
        notifyContactRequestResolved(saved, false, reason);
        return saved;
    }

    private ContactRequest findOwnedPendingRequest(UUID requestId, UUID candidateId) {
        ContactRequest request = requestRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu mở liên hệ"));
        if (candidateId == null || !candidateId.equals(request.getUserId())) {
            throw new AccessDeniedException("Bạn không có quyền xử lý yêu cầu mở liên hệ này");
        }
        if (request.getStatus() != ContactRequest.ContactRequestStatus.PENDING) {
            throw new IllegalStateException("Yêu cầu mở liên hệ này đã được xử lý trước đó");
        }
        return request;
    }

    private String formatCooldownRemaining(Duration remaining) {
        long totalMinutes = Math.max(1L, remaining.toMinutes());
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        if (hours > 0 && minutes > 0) {
            return hours + " giờ " + minutes + " phút";
        }
        if (hours > 0) {
            return hours + " giờ";
        }
        return minutes + " phút";
    }

    public ContactResponse getContact(UUID companyId, UUID hrId, UUID userId) {
        // M2-10: Gọi HTTP resolveAccessVia (check APPLICATION sang recruitment-service) ngoài DB transaction
        Optional<ContactAccessLog.ViaType> viaOpt = resolveAccessVia(companyId, hrId, userId);
        if (viaOpt.isEmpty()) {
            throw new ContactAccessDeniedException("CONTACT_LOCKED");
        }

        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> loadAndLogContact(companyId, hrId, userId, viaOpt.get()));
        }
        return loadAndLogContact(companyId, hrId, userId, viaOpt.get());
    }

    private ContactResponse loadAndLogContact(UUID companyId, UUID hrId, UUID userId, ContactAccessLog.ViaType via) {
        CandidateProfile profile = profileRepo.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ứng viên"));

        logAccess(companyId, hrId, userId, via);

        return ContactResponse.builder()
                .email(profile.getEmail())
                .phone(profile.getPhone())
                .build();
    }

    @Transactional
    public void logAccess(UUID companyId, UUID hrId, UUID userId, ContactAccessLog.ViaType via) {
        ContactAccessLog accessLog = ContactAccessLog.builder()
                .companyId(companyId)
                .hrId(hrId)
                .userId(userId)
                .via(via)
                .build();
        logRepo.save(accessLog);
        if (meterRegistry != null) {
            Counter.builder("pii_unlock_total")
                    .description("Tổng số lần mở xem thông tin liên hệ (PII) của ứng viên")
                    .register(meterRegistry)
                    .increment();
        }
        log.info("PII contact unlocked [actorId={}, profileId={}, via={}]", hrId, userId, via);
    }

    private void runAfterCommitAsync(Runnable task) {
        Map<String, String> mdcSnapshot = org.slf4j.MDC.getCopyOfContextMap();
        Runnable launch = () -> CompletableFuture.runAsync(() -> {
            Map<String, String> previous = org.slf4j.MDC.getCopyOfContextMap();
            try {
                if (mdcSnapshot != null) {
                    org.slf4j.MDC.setContextMap(mdcSnapshot);
                } else {
                    org.slf4j.MDC.clear();
                }
                task.run();
            } finally {
                if (previous != null) {
                    org.slf4j.MDC.setContextMap(previous);
                } else {
                    org.slf4j.MDC.clear();
                }
            }
        });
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

    private String resolveCompanyName(UUID companyId) {
        if (companyId == null) return "Một doanh nghiệp";
        String seeded = COMPANY_NAMES.get(companyId);
        if (seeded != null) return seeded;
        Map<UUID, String> fetched = fetchCompanyNames(List.of(companyId));
        return fetched.getOrDefault(companyId, "Doanh nghiệp");
    }

    private Map<UUID, String> fetchCompanyNames(java.util.Collection<UUID> companyIds) {
        if (companyIds == null || companyIds.isEmpty()) return Map.of();
        List<UUID> missing = companyIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .filter(id -> !COMPANY_NAMES.containsKey(id))
                .toList();
        if (missing.isEmpty()) return Map.of();
        try {
            String baseUrl = jobServiceUrl != null && !jobServiceUrl.isBlank()
                    ? jobServiceUrl.replaceAll("/+$", "")
                    : "http://job-service:8085";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                headers.set("X-Internal-Service-Token", internalServiceToken.trim());
            }
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/jobs/internal/companies/names",
                    HttpMethod.POST,
                    new HttpEntity<>(missing, headers),
                    new org.springframework.core.ParameterizedTypeReference<>() {});
            Map<String, Object> body = response.getBody();
            Object data = body != null ? body.get("data") : null;
            if (data instanceof Map<?, ?> map) {
                Map<UUID, String> resolved = new java.util.HashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        try {
                            resolved.put(UUID.fromString(entry.getKey().toString()), entry.getValue().toString());
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                return resolved;
            }
        } catch (Exception ex) {
            log.debug("Could not resolve company names from job-service: {}", ex.getMessage());
        }
        return Map.of();
    }

    private void notifyCandidateContactRequestSubmitted(ContactRequest req) {
        if (notificationClient == null || req == null || req.getUserId() == null) return;
        UUID reqId = req.getId();
        UUID candidateId = req.getUserId();
        UUID companyId = req.getCompanyId();
        runAfterCommitAsync(() -> {
            try {
                String companyName = resolveCompanyName(companyId);
                Map<String, String> meta = Map.of(
                        "kind", "CONTACT_REQUEST_SUBMITTED",
                        "requestId", reqId != null ? reqId.toString() : "",
                        "companyId", companyId != null ? companyId.toString() : "");
                notificationClient.sendNotification(
                        candidateId,
                        "CANDIDATE",
                        "CONTACT_REQUEST_SUBMITTED",
                        "Nhà tuyển dụng muốn xem thông tin liên hệ của bạn",
                        companyName + " vừa gửi yêu cầu xem Email và Số điện thoại của bạn. Vui lòng xem xét và phản hồi.",
                        "/candidate/contact-requests",
                        meta,
                        reqId != null ? "contact-req-new:" + reqId + ":" + candidateId : null);
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo yêu cầu mở liên hệ tới ứng viên (requestId={}): {}", reqId, ex.getMessage());
            }
        });
    }

    private void notifyContactRequestResolved(ContactRequest req, boolean approved, String rejectReason) {
        if (notificationClient == null || req == null) return;
        UUID reqId = req.getId();
        UUID candidateId = req.getUserId();
        UUID hrId = req.getHrId();
        UUID companyId = req.getCompanyId();
        String candidateName = candidateId != null
                ? profileRepo.findByUserId(candidateId)
                        .map(CandidateProfile::getFullName)
                        .filter(StringUtils::hasText)
                        .orElse("Ứng viên")
                : "Ứng viên";
        String reasonSuffix = (!approved && StringUtils.hasText(rejectReason)) ? " Lý do: " + rejectReason.trim() : "";

        runAfterCommitAsync(() -> {
            try {
                List<UUID> targetHrs = hrId != null
                        ? List.of(hrId)
                        : (authClient != null ? authClient.listActiveHrUserIdsByCompany(companyId, internalServiceToken) : List.of());
                Map<String, String> meta = Map.of(
                        "kind", approved ? "CONTACT_REQUEST_APPROVED" : "CONTACT_REQUEST_REJECTED",
                        "requestId", reqId != null ? reqId.toString() : "",
                        "candidateUserId", candidateId != null ? candidateId.toString() : "");
                String hrActionUrl = candidateId != null ? "/hr/candidates/" + candidateId : "/hr/candidates";
                for (UUID targetHr : targetHrs) {
                    if (targetHr == null) continue;
                    notificationClient.sendNotification(
                            targetHr,
                            "HR",
                            "CONTACT_REQUEST_RESOLVED",
                            approved ? "Ứng viên đã chấp thuận yêu cầu mở liên hệ" : "Ứng viên đã từ chối yêu cầu mở liên hệ",
                            approved
                                    ? candidateName + " đã đồng ý chia sẻ thông tin liên hệ với bạn. Bạn có thể mở xem Email và Số điện thoại ngay."
                                    : candidateName + " đã từ chối yêu cầu xem thông tin liên hệ." + reasonSuffix,
                            hrActionUrl,
                            meta,
                            reqId != null ? "contact-req-res:" + reqId + ":" + targetHr : null);
                }
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo kết quả duyệt mở liên hệ (requestId={}): {}", reqId, ex.getMessage());
            }
        });
    }

    @Transactional(readOnly = true)
    public List<ContactAccessLog> getAccessLogs(UUID companyId, UUID userId, OffsetDateTime from, OffsetDateTime to) {
        if (from != null && to != null) {
            return logRepo.findByDateRange(from, to).stream()
                    .filter(l -> companyId == null || l.getCompanyId().equals(companyId))
                    .filter(l -> userId == null || l.getUserId().equals(userId))
                    .toList();
        }
        if (companyId != null && userId != null) {
            return logRepo.findByCompanyIdAndUserId(companyId, userId);
        }
        if (companyId != null) {
            return logRepo.findByCompanyId(companyId);
        }
        if (userId != null) {
            return logRepo.findByUserId(userId);
        }
        return logRepo.findAll();
    }

    @Transactional(readOnly = true)
    public List<ContactAccessLog> getMyAccessLogs(UUID userId) {
        return logRepo.findByUserId(userId);
    }

    public List<ContactAccessLogDto> getMyAccessLogsWithCompanyName(UUID userId) {
        List<ContactAccessLog> logs = logRepo.findByUserId(userId);
        return enrichAccessLogs(logs);
    }

    public List<ContactAccessLogDto> getAccessLogsWithCompanyName(UUID companyId, UUID userId, OffsetDateTime from, OffsetDateTime to) {
        List<ContactAccessLog> logs = getAccessLogs(companyId, userId, from, to);
        return enrichAccessLogs(logs);
    }

    private List<ContactAccessLogDto> enrichAccessLogs(List<ContactAccessLog> logs) {
        if (logs.isEmpty()) return List.of();
        Map<UUID, String> companyNames = resolveCompanyNamesMap(
                logs.stream().map(ContactAccessLog::getCompanyId).toList());
        Map<UUID, CandidateProfile> profilesById = loadCandidateProfilesMap(
                logs.stream().map(ContactAccessLog::getUserId).toList());
        Map<UUID, com.example.profileservice.dto.AuthUserDto> hrUsersById = loadAuthUsersMap(
                logs.stream().map(ContactAccessLog::getHrId).toList());

        return logs.stream()
                .map(logItem -> {
                    CandidateProfile cp = profilesById.get(logItem.getUserId());
                    com.example.profileservice.dto.AuthUserDto hr = hrUsersById.get(logItem.getHrId());
                    return ContactAccessLogDto.from(
                            logItem,
                            companyNames.get(logItem.getCompanyId()),
                            hr != null ? hr.fullName() : null,
                            hr != null ? hr.email() : null,
                            cp != null ? cp.getFullName() : null,
                            cp != null ? cp.getEmail() : null);
                })
                .toList();
    }

    public List<com.example.profileservice.dto.ContactRequestDto> getContactRequestsForCandidate(
            UUID candidateId,
            ContactRequest.ContactRequestStatus status) {
        if (candidateId == null) {
            return List.of();
        }
        ContactRequestDbSnapshot snapshot = runReadOnlySnapshot(() -> {
            List<ContactRequest> requests = status != null
                    ? requestRepo.findByUserIdAndStatusOrderByCreatedAtDesc(candidateId, status)
                    : requestRepo.findByUserIdOrderByCreatedAtDesc(candidateId);
            if (requests == null || requests.isEmpty()) {
                return new ContactRequestDbSnapshot(List.of(), Map.of());
            }
            return new ContactRequestDbSnapshot(
                    requests,
                    loadCandidateProfilesMap(requests.stream().map(ContactRequest::getUserId).toList()));
        });
        return enrichContactRequestSnapshot(snapshot);
    }

    public List<com.example.profileservice.dto.ContactRequestDto> getContactRequestDtos(
            ContactRequest.ContactRequestStatus status) {
        ContactRequestDbSnapshot snapshot = loadContactRequestSnapshotInReadOnlyTx(status);
        return enrichContactRequestSnapshot(snapshot);
    }

    private List<com.example.profileservice.dto.ContactRequestDto> enrichContactRequestSnapshot(
            ContactRequestDbSnapshot snapshot) {
        if (snapshot == null || snapshot.requests() == null || snapshot.requests().isEmpty()) {
            return List.of();
        }
        Map<UUID, String> companyNames = resolveCompanyNamesMap(
                snapshot.requests().stream().map(ContactRequest::getCompanyId).toList());
        Map<UUID, com.example.profileservice.dto.AuthUserDto> hrUsersById = loadAuthUsersMap(
                snapshot.requests().stream().map(ContactRequest::getHrId).toList());

        return snapshot.requests().stream()
                .map(req -> {
                    CandidateProfile cp = snapshot.profilesById().get(req.getUserId());
                    com.example.profileservice.dto.AuthUserDto hr = hrUsersById.get(req.getHrId());
                    return com.example.profileservice.dto.ContactRequestDto.from(
                            req,
                            companyNames.get(req.getCompanyId()),
                            hr != null ? hr.fullName() : null,
                            hr != null ? hr.email() : null,
                            cp != null ? cp.getFullName() : null,
                            cp != null ? cp.getEmail() : null);
                })
                .toList();
    }

    private ContactRequestDbSnapshot loadContactRequestSnapshotInReadOnlyTx(
            ContactRequest.ContactRequestStatus status) {
        return runReadOnlySnapshot(() -> loadContactRequestSnapshot(status));
    }

    private ContactRequestDbSnapshot runReadOnlySnapshot(
            java.util.function.Supplier<ContactRequestDbSnapshot> supplier) {
        PlatformTransactionManager effectiveTxManager = transactionManager != null
                ? transactionManager
                : (transactionTemplate != null ? transactionTemplate.getTransactionManager() : null);
        if (effectiveTxManager != null) {
            TransactionTemplate readOnlyTx = new TransactionTemplate(effectiveTxManager);
            readOnlyTx.setReadOnly(true);
            return readOnlyTx.execute(txStatus -> supplier.get());
        }
        if (transactionTemplate != null) {
            return transactionTemplate.execute(txStatus -> supplier.get());
        }
        return supplier.get();
    }

    private ContactRequestDbSnapshot loadContactRequestSnapshot(ContactRequest.ContactRequestStatus status) {
        List<ContactRequest> requests = status != null ? getRequestsByStatus(status) : getAllRequests();
        if (requests.isEmpty()) {
            return new ContactRequestDbSnapshot(List.of(), Map.of());
        }
        Map<UUID, CandidateProfile> profilesById = loadCandidateProfilesMap(
                requests.stream().map(ContactRequest::getUserId).toList());
        return new ContactRequestDbSnapshot(requests, profilesById);
    }

    private record ContactRequestDbSnapshot(
            List<ContactRequest> requests,
            Map<UUID, CandidateProfile> profilesById) {}

    private Map<UUID, String> resolveCompanyNamesMap(List<UUID> companyIds) {
        Map<UUID, String> resolved = new java.util.HashMap<>(COMPANY_NAMES);
        resolved.putAll(fetchCompanyNames(companyIds));
        return resolved;
    }

    private Map<UUID, CandidateProfile> loadCandidateProfilesMap(List<UUID> rawUserIds) {
        List<UUID> candidateIds = rawUserIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, CandidateProfile> profilesById = new java.util.HashMap<>();
        if (!candidateIds.isEmpty()) {
            for (CandidateProfile profile : profileRepo.findAllById(candidateIds)) {
                if (profile != null && profile.getUserId() != null) {
                    profilesById.put(profile.getUserId(), profile);
                }
            }
        }
        return profilesById;
    }

    private Map<UUID, com.example.profileservice.dto.AuthUserDto> loadAuthUsersMap(List<UUID> rawUserIds) {
        Map<UUID, com.example.profileservice.dto.AuthUserDto> usersById = new java.util.HashMap<>();
        if (authClient == null || !StringUtils.hasText(internalServiceToken)) {
            return usersById;
        }
        List<UUID> distinctIds = rawUserIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (!distinctIds.isEmpty()) {
            try {
                usersById.putAll(authClient.getUsersByIds(distinctIds, internalServiceToken));
            } catch (Exception ex) {
                log.debug("Unable to batch enrich HR info for {} users: {}", distinctIds.size(), ex.getMessage());
            }
        }
        return usersById;
    }

    @Transactional(readOnly = true)
    public List<ContactRequest> getPendingRequestsForUser(UUID userId) {
        return requestRepo.findPendingByUserId(userId);
    }

    public List<ContactRequest> getAllRequests() {
        return requestRepo.findAll();
    }

    public List<ContactRequest> getRequestsByStatus(ContactRequest.ContactRequestStatus status) {
        return requestRepo.findByStatus(status);
    }

    // DTO
    @lombok.Value @lombok.Builder @lombok.AllArgsConstructor
    public static class ContactResponse {
        String email;
        String phone;
    }

    public static class ContactAccessDeniedException extends RuntimeException {
        public ContactAccessDeniedException(String message) { super(message); }
    }
}