package com.example.jobservice.internalproposal;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateEligibilityDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalCandidateRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalMessageRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalRepository;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.domain.InternDisciplinaryRestriction;
import com.example.jobservice.job.domain.InternDisciplinaryRestrictionRepository;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalProposalCandidateMaskingTest {

    @Mock private InternalInternshipProposalRepository proposalRepository;
    @Mock private InternalInternshipProposalCandidateRepository candidateRepository;
    @Mock private InternalInternshipProposalMessageRepository messageRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private AuthClient authClient;
    @Mock private InternalIocSyncClient iocSyncClient;
    @Mock private NotificationClient notificationClient;
    @Mock private JobEnrolledCandidateRepository enrolledCandidateRepository;
    @Mock private InternDisciplinaryRestrictionRepository restrictionRepository;
    @Mock private JobRepository jobRepository;

    private InternalProposalService service;

    @BeforeEach
    void setUp() {
        service = new InternalProposalService(
                proposalRepository,
                candidateRepository,
                messageRepository,
                companyRepository,
                authClient,
                iocSyncClient,
                notificationClient);
        service.setEnrolledCandidateRepository(enrolledCandidateRepository);
        service.setRestrictionRepository(restrictionRepository);
        service.setJobRepository(jobRepository);
    }

    @Test
    void hrCaller_masksEmailDisciplineAndCompetitorInfo_whileKeepingNameClassAndEligibleFlag() {
        UUID revokedUserId = UUID.randomUUID();
        UUID competitorUserId = UUID.randomUUID();
        UUID freeUserId = UUID.randomUUID();

        List<CandidateLookupDto> rawCandidates = List.of(
                new CandidateLookupDto(revokedUserId, "Nguyen Van A", "secret-a@rikkei.vn", "RA-JAVA-01"),
                new CandidateLookupDto(competitorUserId, "Tran Thi B", "secret-b@rikkei.vn", "RA-JAVA-01"),
                new CandidateLookupDto(freeUserId, "Le Van C", "secret-c@rikkei.vn", "RA-JAVA-02")
        );
        when(iocSyncClient.searchCandidates("")).thenReturn(rawCandidates);
        when(enrolledCandidateRepository.findByUserIdInAndStatus(
                List.of(revokedUserId, competitorUserId, freeUserId),
                JobEnrolledCandidate.STATUS_ACTIVE)).thenReturn(List.of());

        InternDisciplinaryRestriction revoked = new InternDisciplinaryRestriction();
        revoked.setUserId(revokedUserId);
        revoked.setRestrictionType(InternDisciplinaryRestriction.TYPE_GLOBAL_INTERNAL_REVOKED);
        revoked.setActive(true);
        when(restrictionRepository.findByUserIdInAndActiveTrue(anyList())).thenReturn(List.of(revoked));

        UUID competitorJobId = UUID.randomUUID();
        when(iocSyncClient.findActiveInternships(anyList())).thenReturn(Map.of(
                competitorUserId,
                new InternalIocSyncClient.ActiveInternshipMatch(
                        competitorUserId, competitorJobId, "Cong ty Doi Thu Secret", "IOC-Q4", "PLACEMENT")
        ));

        UserPrincipal hrUser = UserPrincipal.of(UUID.randomUUID(), "hr@co.vn", "HR", "HR", UUID.randomUUID());
        UserPrincipal mentorUser = UserPrincipal.of(UUID.randomUUID(), "mentor@rikkei.vn", "Mentor", "MENTOR", null);

        List<CandidateLookupDto> hrLookup = service.searchCandidates(hrUser, "");
        assertThat(hrLookup).hasSize(3);
        assertThat(hrLookup).allSatisfy(c -> {
            assertThat(c.fullName()).isNotBlank();
            assertThat(c.classCode()).isNotBlank();
            assertThat(c.email()).isNull();
        });

        List<CandidateEligibilityDto> hrEligibility = service.listCandidatesWithEligibility(hrUser, "IOC-Q4", null, "");
        assertThat(hrEligibility).hasSize(3);
        assertThat(hrEligibility.get(0)).satisfies(c -> {
            assertThat(c.userId()).isEqualTo(revokedUserId);
            assertThat(c.fullName()).isEqualTo("Nguyen Van A");
            assertThat(c.classCode()).isEqualTo("RA-JAVA-01");
            assertThat(c.email()).isNull();
            assertThat(c.eligible()).isFalse();
            assertThat(c.globalRevoked()).isFalse();
            assertThat(c.batchSuspended()).isFalse();
            assertThat(c.ineligibleReason()).isNull();
            assertThat(c.hasActiveInternship()).isFalse();
            assertThat(c.activeInternshipLabel()).isNull();
        });
        assertThat(hrEligibility.get(1)).satisfies(c -> {
            assertThat(c.userId()).isEqualTo(competitorUserId);
            assertThat(c.eligible()).isFalse();
            assertThat(c.email()).isNull();
            assertThat(c.ineligibleReason()).isNull();
            assertThat(c.activeInternshipLabel()).isNull();
        });
        assertThat(hrEligibility.get(2)).satisfies(c -> {
            assertThat(c.userId()).isEqualTo(freeUserId);
            assertThat(c.eligible()).isTrue();
            assertThat(c.email()).isNull();
        });

        // Mentor/Staff still see full diagnostic info
        List<CandidateEligibilityDto> mentorEligibility = service.listCandidatesWithEligibility(mentorUser, "IOC-Q4", null, "");
        assertThat(mentorEligibility.get(0).email()).isEqualTo("secret-a@rikkei.vn");
        assertThat(mentorEligibility.get(0).globalRevoked()).isTrue();
        assertThat(mentorEligibility.get(0).ineligibleReason()).isNotBlank();
        assertThat(mentorEligibility.get(1).activeInternshipLabel()).isEqualTo("Cong ty Doi Thu Secret");

        // HR searching by raw email cannot enumerate hidden emails
        when(iocSyncClient.searchCandidates("secret-a@rikkei.vn")).thenReturn(List.of(rawCandidates.get(0)));
        assertThat(service.searchCandidates(hrUser, "secret-a@rikkei.vn")).isEmpty();
    }
}
