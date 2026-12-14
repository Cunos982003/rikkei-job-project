package com.example.profileservice.service;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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

    // Static company name mapping from seed data
    private static final Map<UUID, String> COMPANY_NAMES = Map.of(
            UUID.fromString("11111111-1111-4111-8111-111111111111"), "Rikkeisoft",
            UUID.fromString("22222222-2222-4222-8222-222222222222"), "Rikkeisoft Digital Solutions",
            UUID.fromString("33333333-3333-4333-8333-333333333333"), "FPT Software",
            UUID.fromString("44444444-4444-4444-8444-444444444444"), "Viettel Solutions",
            UUID.fromString("55555555-5555-4555-8555-555555555555"), "VNG Corporation"
    );

    // Shared function - used by ALL APIs returning candidate info
    @Transactional(readOnly = true)
    public boolean canSeeContact(UUID companyId, UUID userId) {
        // Check 1: Candidate applied to this company's job
        if (hasApplication(companyId, userId)) {
            return true;
        }
        // Check 2: STAFF approved contact request
        return requestRepo.countApprovedRequest(companyId, userId) > 0;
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

    @Transactional
    public ContactRequest requestContactAccess(UUID companyId, UUID hrId, UUID userId, UUID jobId, String reason) {
        // Check if already has pending or approved request
        Optional<ContactRequest> existing = requestRepo.findByCompanyIdAndUserIdAndJobId(companyId, userId, jobId);
        if (existing.isPresent()) {
            ContactRequest cr = existing.get();
            if (cr.getStatus() == ContactRequest.ContactRequestStatus.PENDING) {
                throw new IllegalStateException("Yêu cầu mở liên hệ đang chờ duyệt");
            }
            if (cr.getStatus() == ContactRequest.ContactRequestStatus.APPROVED) {
                throw new IllegalStateException("Đã được duyệt mở liên hệ");
            }
            // If REJECTED, allow new request
        }

        ContactRequest request = ContactRequest.builder()
                .companyId(companyId)
                .userId(userId)
                .jobId(jobId)
                .reason(reason)
                .status(ContactRequest.ContactRequestStatus.PENDING)
                .build();
        return requestRepo.save(request);
    }

    @Transactional
    public ContactRequest approveRequest(UUID requestId, UUID staffId) {
        ContactRequest request = requestRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu"));
        if (request.getStatus() != ContactRequest.ContactRequestStatus.PENDING) {
            throw new IllegalStateException("Chỉ duyệt được yêu cầu đang chờ");
        }
        request.setStatus(ContactRequest.ContactRequestStatus.APPROVED);
        request.setReviewedBy(staffId);
        request.setReviewedAt(OffsetDateTime.now());
        return requestRepo.save(request);
    }

    @Transactional
    public ContactRequest rejectRequest(UUID requestId, UUID staffId, String reason) {
        ContactRequest request = requestRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu"));
        if (request.getStatus() != ContactRequest.ContactRequestStatus.PENDING) {
            throw new IllegalStateException("Chỉ từ chối được yêu cầu đang chờ");
        }
        request.setStatus(ContactRequest.ContactRequestStatus.REJECTED);
        request.setReviewedBy(staffId);
        request.setReviewedAt(OffsetDateTime.now());
        // Could store rejection reason in a separate field or log
        return requestRepo.save(request);
    }

    @Transactional
    public ContactResponse getContact(UUID companyId, UUID hrId, UUID userId) {
        if (!canSeeContact(companyId, userId)) {
            throw new ContactAccessDeniedException("CONTACT_LOCKED");
        }

        CandidateProfile profile = profileRepo.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ứng viên"));

        // Log access
        ContactAccessLog.ViaType via = hasApplication(companyId, userId)
                ? ContactAccessLog.ViaType.APPLICATION
                : ContactAccessLog.ViaType.APPROVED_REQUEST;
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

    @Transactional(readOnly = true)
    public List<ContactAccessLogDto> getMyAccessLogsWithCompanyName(UUID userId) {
        List<ContactAccessLog> logs = logRepo.findByUserId(userId);
        return enrichWithCompanyNames(logs);
    }

    @Transactional(readOnly = true)
    public List<ContactAccessLogDto> getAccessLogsWithCompanyName(UUID companyId, UUID userId, OffsetDateTime from, OffsetDateTime to) {
        List<ContactAccessLog> logs = getAccessLogs(companyId, userId, from, to);
        return enrichWithCompanyNames(logs);
    }

    private List<ContactAccessLogDto> enrichWithCompanyNames(List<ContactAccessLog> logs) {
        if (logs.isEmpty()) return List.of();

        return logs.stream()
                .map(log -> ContactAccessLogDto.from(log, COMPANY_NAMES.get(log.getCompanyId())))
                .toList();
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