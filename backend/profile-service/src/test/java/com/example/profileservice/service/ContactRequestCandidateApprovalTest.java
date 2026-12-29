package com.example.profileservice.service;

import com.example.profileservice.client.ProfileNotificationClient;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ContactRequest;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ContactAccessLogRepository;
import com.example.profileservice.repository.ContactRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.client.RestTemplate;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContactRequestCandidateApprovalTest {

    private ContactRequestRepository requestRepo;
    private ContactAccessLogRepository logRepo;
    private CandidateProfileRepository profileRepo;
    private UploadLimitSettingsClient settingsClient;
    private ContactAccessService service;

    private final UUID companyId = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private final UUID hrId = UUID.randomUUID();
    private final UUID candidateId = UUID.randomUUID();
    private final UUID otherCandidateId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        requestRepo = mock(ContactRequestRepository.class);
        logRepo = mock(ContactAccessLogRepository.class);
        profileRepo = mock(CandidateProfileRepository.class);
        settingsClient = mock(UploadLimitSettingsClient.class);
        service = new ContactAccessService(requestRepo, logRepo, profileRepo, mock(RestTemplate.class));
        service.setSettingsClient(settingsClient);

        when(settingsClient.getContactRequestCooldownDays()).thenReturn(1);
        when(requestRepo.save(any(ContactRequest.class))).thenAnswer(inv -> {
            ContactRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(UUID.randomUUID());
            return r;
        });
    }

    @Test
    void candidateCanApproveOwnPendingRequestAndRejectNonOwner() {
        UUID reqId = UUID.randomUUID();
        ContactRequest req = ContactRequest.builder()
                .id(reqId)
                .companyId(companyId)
                .hrId(hrId)
                .userId(candidateId)
                .reason("Mời phỏng vấn Backend")
                .status(ContactRequest.ContactRequestStatus.PENDING)
                .build();
        when(requestRepo.findById(reqId)).thenReturn(Optional.of(req));

        assertThatThrownBy(() -> service.approveRequestByCandidate(reqId, otherCandidateId))
                .isInstanceOf(AccessDeniedException.class);

        ContactRequest approved = service.approveRequestByCandidate(reqId, candidateId);
        assertThat(approved.getStatus()).isEqualTo(ContactRequest.ContactRequestStatus.APPROVED);
        assertThat(approved.getReviewedBy()).isEqualTo(candidateId);
        assertThat(approved.getReviewedAt()).isNotNull();
    }

    @Test
    void candidateCanRejectOwnPendingRequestWithReason() {
        UUID reqId = UUID.randomUUID();
        ContactRequest req = ContactRequest.builder()
                .id(reqId)
                .companyId(companyId)
                .hrId(hrId)
                .userId(candidateId)
                .reason("Mời phỏng vấn")
                .status(ContactRequest.ContactRequestStatus.PENDING)
                .build();
        when(requestRepo.findById(reqId)).thenReturn(Optional.of(req));

        assertThatThrownBy(() -> service.rejectRequestByCandidate(reqId, otherCandidateId, "Không phù hợp"))
                .isInstanceOf(AccessDeniedException.class);

        ContactRequest rejected = service.rejectRequestByCandidate(reqId, candidateId, "Chưa có nhu cầu");
        assertThat(rejected.getStatus()).isEqualTo(ContactRequest.ContactRequestStatus.REJECTED);
        assertThat(rejected.getReviewedBy()).isEqualTo(candidateId);
        assertThat(rejected.getRejectReason()).isEqualTo("Chưa có nhu cầu");
    }

    @Test
    void hrBlockedWithinCooldownAndAllowedAfterCooldownOrWhenDisabled() {
        when(requestRepo.countApprovedRequestForHr(hrId, candidateId)).thenReturn(0L);
        when(requestRepo.countPendingRequestForHr(hrId, candidateId)).thenReturn(0L);

        ContactRequest recentRejected = ContactRequest.builder()
                .id(UUID.randomUUID())
                .companyId(companyId)
                .hrId(hrId)
                .userId(candidateId)
                .reason("Xin liên hệ lần 1")
                .status(ContactRequest.ContactRequestStatus.REJECTED)
                .reviewedAt(OffsetDateTime.now().minusHours(6))
                .createdAt(OffsetDateTime.now().minusHours(8))
                .build();
        when(requestRepo.findTopByHrIdAndUserIdOrderByCreatedAtDesc(hrId, candidateId))
                .thenReturn(Optional.of(recentRejected));

        assertThatThrownBy(() -> service.requestContactAccess(companyId, hrId, candidateId, null, "Xin liên hệ lần 2"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1 ngày/lần");

        // Admin tắt cooldown (= 0 ngày) -> gửi lại được ngay
        when(settingsClient.getContactRequestCooldownDays()).thenReturn(0);
        ContactRequest created = service.requestContactAccess(companyId, hrId, candidateId, null, "Xin liên hệ lại");
        assertThat(created.getStatus()).isEqualTo(ContactRequest.ContactRequestStatus.PENDING);

        // Cooldown 1 ngày nhưng đã qua 25 giờ -> cho phép gửi lại
        when(settingsClient.getContactRequestCooldownDays()).thenReturn(1);
        recentRejected.setReviewedAt(OffsetDateTime.now().minusHours(25));
        ContactRequest createdAfterWait = service.requestContactAccess(companyId, hrId, candidateId, null, "Xin liên hệ sau 1 ngày");
        assertThat(createdAfterWait.getStatus()).isEqualTo(ContactRequest.ContactRequestStatus.PENDING);
        verify(profileRepo, org.mockito.Mockito.never()).save(any(CandidateProfile.class));
    }

    @Test
    void requestContactAccessDoesNotFailWhenNotificationClientNull() {
        when(requestRepo.countApprovedRequestForHr(hrId, candidateId)).thenReturn(0L);
        when(requestRepo.countPendingRequestForHr(hrId, candidateId)).thenReturn(0L);
        when(requestRepo.findTopByHrIdAndUserIdOrderByCreatedAtDesc(hrId, candidateId))
                .thenReturn(Optional.empty());

        ContactRequest saved = service.requestContactAccess(companyId, hrId, candidateId, null, "Cần trao đổi JD");
        assertThat(saved.getStatus()).isEqualTo(ContactRequest.ContactRequestStatus.PENDING);
        assertThat(saved.getUserId()).isEqualTo(candidateId);
        // Notification client not attached in unit test -> silently no-op
        assertThat(ProfileNotificationClient.class).isNotNull();
    }

    @Test
    void hrBlockedWhenCandidateProfileIsPrivate() {
        CandidateProfile privateProfile = CandidateProfile.builder()
                .userId(candidateId)
                .visibility(com.example.profileservice.common.domain.Visibility.PRIVATE)
                .build();
        when(profileRepo.findByUserId(candidateId)).thenReturn(Optional.of(privateProfile));

        assertThatThrownBy(() -> service.requestContactAccess(companyId, hrId, candidateId, null, "Muốn liên hệ"))
                .isInstanceOf(AccessDeniedException.class);
        verify(requestRepo, org.mockito.Mockito.never()).save(any());
    }
}
