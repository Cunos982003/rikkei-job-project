package com.example.evidenceservice.service;

import com.example.evidenceservice.dto.InternComplaintDtos.*;
import com.example.evidenceservice.entity.InternComplaint;
import com.example.evidenceservice.repository.InternComplaintHistoryRepository;
import com.example.evidenceservice.repository.InternComplaintRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternComplaintServiceTest {

    @Mock private InternComplaintRepository complaintRepository;
    @Mock private InternComplaintHistoryRepository historyRepository;
    @Mock private JobServiceClient jobServiceClient;
    @Mock private AuthServiceClient authServiceClient;
    @Mock private NotificationClient notificationClient;
    @Mock private AuditEventClient auditEventClient;

    private InternComplaintService service;

    private final UUID companyId = UUID.randomUUID();
    private final UUID hrId = UUID.randomUUID();
    private final UUID staffId = UUID.randomUUID();
    private final UUID mentorId = UUID.randomUUID();
    private final UUID jobId = UUID.randomUUID();
    private final UUID violatingId = UUID.randomUUID();
    private final UUID replacementId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new InternComplaintService(
                complaintRepository, historyRepository, jobServiceClient,
                authServiceClient, notificationClient, auditEventClient);
    }

    @Test
    void fullWorkflow_revisionLoopWithReasonAndSuggestion_thenExecuteAndNotifyBothHrAndMentor() {
        UUID complaintId = UUID.randomUUID();

        when(complaintRepository.existsByJobIdAndViolatingUserIdAndStatusNotIn(eq(jobId), eq(violatingId), any()))
                .thenReturn(false);
        when(jobServiceClient.getEnrollmentContext(jobId, violatingId)).thenReturn(
                new JobServiceClient.EnrollmentContextDto(
                        jobId, "Thực tập Java Banking", companyId, "Rikkeisoft",
                        "IOC-2026-B1", "Đợt B1", mentorId, "Phạm Minh Đức", "mentor1@rikkeijobs.test",
                        violatingId, "Nguyễn Văn A", "a@test.com", true
                ));
        when(authServiceClient.listReviewerIds()).thenReturn(List.of(staffId));
        when(historyRepository.findByComplaintIdOrderByCreatedAtAsc(any())).thenReturn(List.of());

        Map<UUID, InternComplaint> store = new HashMap<>();
        when(complaintRepository.save(any(InternComplaint.class))).thenAnswer(inv -> {
            InternComplaint c = inv.getArgument(0);
            if (c.getId() == null) c.setId(complaintId);
            store.put(c.getId(), c);
            return c;
        });
        when(complaintRepository.findById(complaintId)).thenAnswer(inv -> Optional.ofNullable(store.get(complaintId)));

        // 1. HR creates complaint
        var created = service.createComplaint(hrId, companyId, "HR One", new CreateInternComplaintRequest(
                jobId, violatingId, InternComplaint.VIOLATION_SERIOUS,
                "Bỏ ngang task dự án", "Học viên tự ý nghỉ 5 buổi liên tiếp", "Log chấm công"
        ));
        assertEquals(InternComplaint.STATUS_PENDING_STAFF_REVIEW, created.status());
        verify(notificationClient).sendInAppNotification(eq(staffId), contains("khiếu nại"), any(), eq("/staff/intern-complaints"), any());

        // 2. Staff Step 1 approves & forwards to direct Mentor
        var forwarded = service.staffReviewStep1(complaintId, staffId, "STAFF", "Staff A", new StaffStep1ReviewRequest(
                "APPROVE_TO_MENTOR", InternComplaint.VIOLATION_SERIOUS, "Chuyển Mentor xác minh và đề xuất phương án"));
        assertEquals(InternComplaint.STATUS_ASSIGNED_TO_MENTOR, forwarded.status());
        verify(notificationClient).sendInAppNotification(eq(mentorId), contains("cần bạn xử lý"), any(), eq("/mentor/intern-complaints"), any());

        // 3. Mentor proposes Round 1 (REMOVE_ONLY)
        var round1 = service.mentorProposeResolution(complaintId, mentorId, "Phạm Minh Đức", new MentorResolutionRequest(
                InternComplaint.ACTION_REMOVE_ONLY, "Đề xuất loại bỏ học viên khỏi nhóm", null));
        assertEquals(InternComplaint.STATUS_PENDING_STAFF_APPROVAL, round1.status());
        assertEquals(1, round1.revisionRound());

        // 4. Staff rejects Round 1 with reason + suggestion -> loops back to REVISION_REQUIRED
        var revReq = service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff A", new StaffStep2DecisionRequest(
                "REJECT_FOR_REVISION", null,
                "Nhóm đang thiếu người chạy sprint cuối",
                "Đề xuất chọn thêm 1 học viên dự bị thay thế ngay trong đợt IOC-2026-B1",
                null));
        assertEquals(InternComplaint.STATUS_REVISION_REQUIRED, revReq.status());
        assertEquals("Nhóm đang thiếu người chạy sprint cuối", revReq.staffRejectionReason());
        assertTrue(revReq.staffSuggestion().contains("học viên dự bị"));
        verify(notificationClient).sendInAppNotification(eq(mentorId), contains("chỉnh sửa lại"), contains("Đề xuất từ Staff"), eq("/mentor/intern-complaints"), any());

        // 5. Mentor proposes Round 2 (REMOVE_AND_REPLACE)
        when(authServiceClient.findByIdOrThrowOnFailure(replacementId)).thenReturn(Optional.of(
                new AuthServiceClient.UserSummary(replacementId, "b@test.com", "Trần Văn B", "CANDIDATE")));
        var round2 = service.mentorProposeResolution(complaintId, mentorId, "Phạm Minh Đức", new MentorResolutionRequest(
                InternComplaint.ACTION_REMOVE_AND_REPLACE, "Loại A và bổ sung Trần Văn B thay thế", replacementId));
        assertEquals(InternComplaint.STATUS_PENDING_STAFF_APPROVAL, round2.status());
        assertEquals(2, round2.revisionRound());
        assertEquals(replacementId, round2.replacementUserId());

        // 6. Staff approves & executes -> notifies BOTH HR and Mentor
        when(jobServiceClient.executeComplaintAction(eq(jobId), any())).thenReturn(
                JobServiceClient.ExecutionOutcome.ok(new JobServiceClient.ExecuteComplaintActionData(
                        complaintId, "SYNCED", List.of(), false, "BATCH_SUSPENDED", "Trần Văn B", "b@test.com")));

        var executed = service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff A", new StaffStep2DecisionRequest(
                "APPROVE_AND_EXECUTE", InternComplaint.VIOLATION_ETHICS, null, null, "Đã xác nhận vi phạm đạo đức nghề nghiệp"));
        assertEquals(InternComplaint.STATUS_EXECUTED, executed.status());
        assertEquals(InternComplaint.VIOLATION_ETHICS, executed.effectiveViolationType());

        // Verify 2 mandatory notifications: HR and Mentor
        verify(notificationClient).sendInAppNotification(eq(hrId), contains("giải quyết & thực thi"), contains("Trần Văn B"), eq("/hr/intern-complaints"), any());
        verify(notificationClient).sendInAppNotification(eq(mentorId), contains("duyệt & thực thi"), contains("Trần Văn B"), eq("/mentor/intern-complaints"), any());
        verify(auditEventClient).emitAdminAction(eq("INTERN_COMPLAINT_EXECUTED"), eq("INTERN_COMPLAINT"), eq(complaintId), eq(staffId), any());
    }

    @Test
    void staffStep2_4xxConflict_doesNotTrapInExecutionFailed_and5xxTransitionsToExecutionFailedWithRetry() {
        UUID complaintId = UUID.randomUUID();
        InternComplaint c = new InternComplaint();
        c.setId(complaintId);
        c.setJobId(jobId);
        c.setJobTitle("Private JD");
        c.setCompanyId(companyId);
        c.setCompanyName("Rikkeisoft");
        c.setIocBatchId("IOC-2026-B1");
        c.setHrUserId(hrId);
        c.setViolatingUserId(violatingId);
        c.setMentorId(mentorId);
        c.setViolationType(InternComplaint.VIOLATION_POLICY);
        c.setTitle("Vi phạm");
        c.setDescription("Chi tiết");
        c.setStatus(InternComplaint.STATUS_PENDING_STAFF_APPROVAL);
        c.setProposedAction(InternComplaint.ACTION_REMOVE_AND_REPLACE);
        c.setReplacementUserId(replacementId);

        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(c));
        when(complaintRepository.save(any(InternComplaint.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepository.findByComplaintIdOrderByCreatedAtAsc(complaintId)).thenReturn(List.of());

        // Case A: 4xx business conflict throws 409 without trapping in EXECUTION_FAILED
        when(jobServiceClient.executeComplaintAction(eq(jobId), any()))
                .thenReturn(JobServiceClient.ExecutionOutcome.conflict("Học viên thay thế đã tham gia JD khác"));
        ResponseStatusException conflictEx = assertThrows(ResponseStatusException.class, () ->
                service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff",
                        new StaffStep2DecisionRequest("APPROVE_AND_EXECUTE", null, null, null, null)));
        assertEquals(HttpStatus.CONFLICT, conflictEx.getStatusCode());
        assertEquals(InternComplaint.STATUS_PENDING_STAFF_APPROVAL, c.getStatus());

        // Case B: 5xx / retryable failure sets EXECUTION_FAILED (no completion notifications)
        when(jobServiceClient.executeComplaintAction(eq(jobId), any()))
                .thenReturn(JobServiceClient.ExecutionOutcome.retryable("Timeout kết nối job-service"));
        var failed = service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff",
                new StaffStep2DecisionRequest("APPROVE_AND_EXECUTE", null, null, null, null));
        assertEquals(InternComplaint.STATUS_EXECUTION_FAILED, failed.status());
        assertTrue(failed.executionError().contains("Timeout"));
        verify(notificationClient, never()).sendInAppNotification(eq(hrId), contains("giải quyết & thực thi"), any(), any(), any());

        // Case C: Retry execution succeeds -> transitions to EXECUTED and sends both notifications
        when(jobServiceClient.executeComplaintAction(eq(jobId), any())).thenReturn(
                JobServiceClient.ExecutionOutcome.ok(new JobServiceClient.ExecuteComplaintActionData(
                        complaintId, "SYNCED", List.of(), false, null, "Trần Văn B", "b@test.com")));
        var retried = service.retryExecution(complaintId, staffId, "ADMIN", "Admin A");
        assertEquals(InternComplaint.STATUS_EXECUTED, retried.status());
        verify(notificationClient).sendInAppNotification(eq(hrId), contains("giải quyết & thực thi"), any(), eq("/hr/intern-complaints"), any());
        verify(notificationClient).sendInAppNotification(eq(mentorId), contains("duyệt & thực thi"), any(), eq("/mentor/intern-complaints"), any());
        verify(historyRepository).save(argThat(h ->
                "STAFF_APPROVED_AND_EXECUTED".equals(h.getEventType()) && "ADMIN".equals(h.getActorRole())));
    }

    @Test
    void mentorProposeResolution_rejectsMissingNonCandidateOrAuthUnavailableReplacement() {
        UUID complaintId = UUID.randomUUID();
        InternComplaint c = new InternComplaint();
        c.setId(complaintId);
        c.setJobId(jobId);
        c.setCompanyId(companyId);
        c.setHrUserId(hrId);
        c.setViolatingUserId(violatingId);
        c.setMentorId(mentorId);
        c.setViolationType(InternComplaint.VIOLATION_POLICY);
        c.setTitle("Vi phạm");
        c.setDescription("Chi tiết");
        c.setStatus(InternComplaint.STATUS_ASSIGNED_TO_MENTOR);

        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(c));

        when(authServiceClient.findByIdOrThrowOnFailure(replacementId)).thenReturn(Optional.empty());
        ResponseStatusException missingEx = assertThrows(ResponseStatusException.class, () ->
                service.mentorProposeResolution(complaintId, mentorId, "Mentor",
                        new MentorResolutionRequest(InternComplaint.ACTION_REMOVE_AND_REPLACE, "Thay thế", replacementId)));
        assertEquals(HttpStatus.BAD_REQUEST, missingEx.getStatusCode());

        when(authServiceClient.findByIdOrThrowOnFailure(replacementId)).thenReturn(Optional.of(
                new AuthServiceClient.UserSummary(replacementId, "hr@test.com", "HR User", "HR")));
        ResponseStatusException wrongRoleEx = assertThrows(ResponseStatusException.class, () ->
                service.mentorProposeResolution(complaintId, mentorId, "Mentor",
                        new MentorResolutionRequest(InternComplaint.ACTION_REMOVE_AND_REPLACE, "Thay thế", replacementId)));
        assertEquals(HttpStatus.BAD_REQUEST, wrongRoleEx.getStatusCode());

        when(authServiceClient.findByIdOrThrowOnFailure(replacementId))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "auth down"));
        ResponseStatusException downEx = assertThrows(ResponseStatusException.class, () ->
                service.mentorProposeResolution(complaintId, mentorId, "Mentor",
                        new MentorResolutionRequest(InternComplaint.ACTION_REMOVE_AND_REPLACE, "Thay thế", replacementId)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, downEx.getStatusCode());
    }

    @Test
    void adminReviewStep1_recordsAdminRoleInHistory() {
        UUID complaintId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        InternComplaint c = new InternComplaint();
        c.setId(complaintId);
        c.setJobId(jobId);
        c.setJobTitle("Private JD");
        c.setCompanyId(companyId);
        c.setCompanyName("Rikkeisoft");
        c.setHrUserId(hrId);
        c.setViolatingUserId(violatingId);
        c.setMentorId(mentorId);
        c.setViolationType(InternComplaint.VIOLATION_POLICY);
        c.setTitle("Vi phạm");
        c.setDescription("Chi tiết");
        c.setStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);

        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(c));
        when(complaintRepository.save(any(InternComplaint.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepository.findByComplaintIdOrderByCreatedAtAsc(complaintId)).thenReturn(List.of());

        service.staffReviewStep1(complaintId, adminId, "ROLE_ADMIN", "Admin Root",
                new StaffStep1ReviewRequest("APPROVE_TO_MENTOR", null, "Chuyển Mentor xử lý"));

        verify(historyRepository).save(argThat(h ->
                "STAFF_FORWARDED_TO_MENTOR".equals(h.getEventType()) && "ADMIN".equals(h.getActorRole())));
    }

    @Test
    void listForStaff_usesSpecificationPaginationAndBatchLoadsHistories() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        InternComplaint c1 = new InternComplaint();
        c1.setId(id1);
        c1.setJobId(jobId);
        c1.setCompanyId(companyId);
        c1.setStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);
        InternComplaint c2 = new InternComplaint();
        c2.setId(id2);
        c2.setJobId(jobId);
        c2.setCompanyId(companyId);
        c2.setStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);

        var h1 = new com.example.evidenceservice.entity.InternComplaintHistory();
        h1.setId(UUID.randomUUID());
        h1.setComplaintId(id1);
        h1.setEventType("CREATED");
        h1.setActorRole("HR");
        h1.setToStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);

        var page = new org.springframework.data.domain.PageImpl<>(
                List.of(c1, c2),
                org.springframework.data.domain.PageRequest.of(0, 10),
                2
        );
        when(complaintRepository.findAll(
                any(org.springframework.data.jpa.domain.Specification.class),
                any(org.springframework.data.domain.Pageable.class)
        )).thenReturn(page);
        when(historyRepository.findByComplaintIdInOrderByCreatedAtAsc(List.of(id1, id2)))
                .thenReturn(List.of(h1));

        var result = service.listForStaff("PENDING_STAFF_REVIEW", companyId, jobId, 0, 10);

        assertEquals(2, result.items().size());
        assertEquals(2L, result.pagination().totalElements());
        assertEquals(1, result.items().get(0).histories().size());
        assertTrue(result.items().get(1).histories().isEmpty());
        verify(historyRepository).findByComplaintIdInOrderByCreatedAtAsc(List.of(id1, id2));
        verify(historyRepository, never()).findByComplaintIdOrderByCreatedAtAsc(any());
    }

    @Test
    void privateJob_blocksOtherHrFromCreatingViewingListingOrCancelingComplaint() {
        UUID otherHrId = UUID.randomUUID();
        UUID complaintId = UUID.randomUUID();

        when(complaintRepository.existsByJobIdAndViolatingUserIdAndStatusNotIn(eq(jobId), eq(violatingId), any()))
                .thenReturn(false);
        when(jobServiceClient.getEnrollmentContext(jobId, violatingId)).thenReturn(
                new JobServiceClient.EnrollmentContextDto(
                        jobId, "Private IOC", companyId, "Rikkeisoft",
                        "IOC-2026-B1", "Đợt B1", mentorId, "Mentor", "mentor@rikkei.vn",
                        violatingId, "SV", "sv@rikkei.vn", true, hrId
                ));

        ResponseStatusException createEx = assertThrows(ResponseStatusException.class, () ->
                service.createComplaint(otherHrId, companyId, "HR 2", new CreateInternComplaintRequest(
                        jobId, violatingId, InternComplaint.VIOLATION_POLICY, "Vi phạm", "Chi tiết", null)));
        assertEquals(HttpStatus.FORBIDDEN, createEx.getStatusCode());

        InternComplaint existing = new InternComplaint();
        existing.setId(complaintId);
        existing.setJobId(jobId);
        existing.setCompanyId(companyId);
        existing.setHrUserId(hrId);
        existing.setMentorId(mentorId);
        existing.setStatus(InternComplaint.STATUS_PENDING_STAFF_REVIEW);

        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(existing));
        when(jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, otherHrId))
                .thenReturn(Set.of(jobId));

        ResponseStatusException detailEx = assertThrows(ResponseStatusException.class,
                () -> service.getDetail(complaintId, otherHrId, "HR", companyId));
        assertEquals(HttpStatus.FORBIDDEN, detailEx.getStatusCode());

        ResponseStatusException cancelEx = assertThrows(ResponseStatusException.class,
                () -> service.cancelComplaint(complaintId, otherHrId, "HR", companyId, "hr2@rikkei.vn", "Hủy"));
        assertEquals(HttpStatus.FORBIDDEN, cancelEx.getStatusCode());

        ResponseStatusException filterEx = assertThrows(ResponseStatusException.class,
                () -> service.listForHr(otherHrId, companyId, null, jobId, 0, 20));
        assertEquals(HttpStatus.FORBIDDEN, filterEx.getStatusCode());
    }

    @Test
    void compensationFailureKeepsCompensationPendingAndBlocksTransitionToRevisionOrCancelled() {
        UUID complaintId = UUID.randomUUID();
        InternComplaint c = new InternComplaint();
        c.setId(complaintId);
        c.setJobId(jobId);
        c.setJobTitle("Private JD");
        c.setCompanyId(companyId);
        c.setCompanyName("Rikkeisoft");
        c.setHrUserId(hrId);
        c.setViolatingUserId(violatingId);
        c.setMentorId(mentorId);
        c.setViolationType(InternComplaint.VIOLATION_POLICY);
        c.setTitle("Vi phạm");
        c.setDescription("Chi tiết");
        c.setStatus(InternComplaint.STATUS_EXECUTION_FAILED);

        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(c));
        when(complaintRepository.save(any(InternComplaint.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobServiceClient.compensateComplaintAction(eq(complaintId), eq(staffId), any())).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff A",
                        new StaffStep2DecisionRequest("REJECT_FOR_REVISION", null, "Cần sửa lại", null, null)));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatusCode());
        assertEquals(InternComplaint.STATUS_COMPENSATION_PENDING, c.getStatus());

        // When downstream recovery succeeds on retry -> transitions cleanly to REVISION_REQUIRED
        when(jobServiceClient.compensateComplaintAction(eq(complaintId), eq(staffId), any())).thenReturn(true);
        var revised = service.staffResolutionDecision(complaintId, staffId, "STAFF", "Staff A",
                new StaffStep2DecisionRequest("REJECT_FOR_REVISION", null, "Cần sửa lại", null, null));
        assertEquals(InternComplaint.STATUS_REVISION_REQUIRED, revised.status());
    }

    @Test
    void findRestrictedPrivateJobIdsForHrFailsClosedWhenTokenMissingOrUpstreamUnavailable() {
        JobServiceClient missingTokenClient = new JobServiceClient("http://127.0.0.1:1", "");
        ResponseStatusException missingTokenEx = assertThrows(ResponseStatusException.class, () ->
                missingTokenClient.findRestrictedPrivateJobIdsForHr(companyId, hrId));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, missingTokenEx.getStatusCode());

        JobServiceClient unreachableClient = new JobServiceClient("http://127.0.0.1:1", "internal-token");
        ResponseStatusException upstreamEx = assertThrows(ResponseStatusException.class, () ->
                unreachableClient.findRestrictedPrivateJobIdsForHr(companyId, hrId));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, upstreamEx.getStatusCode());
    }
}
