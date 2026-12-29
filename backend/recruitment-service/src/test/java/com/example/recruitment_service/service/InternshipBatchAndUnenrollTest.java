package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.InternshipBatch;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.InternshipBatchRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternshipBatchAndUnenrollTest {

    @Mock private InternshipBatchRepository batchRepository;
    @Mock private PmBatchClient pmBatchClient;
    @Mock private InternshipPlacementRepository placementRepository;
    @Mock private RecruitmentRepository recruitmentRepository;
    @Mock private UserClient userClient;

    private InternshipBatchService batchService;
    private InternshipPlacementService placementService;

    @BeforeEach
    void setUp() {
        batchService = new InternshipBatchService(batchRepository, pmBatchClient);
        placementService = new InternshipPlacementService(
                placementRepository, recruitmentRepository, pmBatchClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "local-internal-token");
    }

    @Test
    void createBatch_calculatesInclusiveWeeksCorrectly() {
        when(batchRepository.existsByBatchCodeIgnoreCase("IOC-2027-S1")).thenReturn(false);
        when(batchRepository.save(any(InternshipBatch.class))).thenAnswer(inv -> {
            InternshipBatch b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        var created = batchService.createBatch(
                new InternshipBatchService.CreateBatchRequest(
                        "ioc-2027-s1",
                        "Đợt thực tập Mùa Xuân 2027",
                        LocalDate.of(2027, 1, 1),
                        LocalDate.of(2027, 3, 25), // 84 inclusive days = 12 weeks
                        "OPEN",
                        "Đợt đầu năm"
                ),
                UUID.randomUUID()
        );

        assertEquals("IOC-2027-S1", created.batchCode());
        assertEquals(12, created.durationWeeks());
        assertEquals("OPEN", created.status());
    }

    @Test
    void createBatch_rejectsEndDateBeforeStartDate() {
        when(batchRepository.existsByBatchCodeIgnoreCase("IOC-BAD")).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class, () -> batchService.createBatch(
                new InternshipBatchService.CreateBatchRequest(
                        "IOC-BAD",
                        "Đợt sai ngày",
                        LocalDate.of(2027, 5, 10),
                        LocalDate.of(2027, 5, 1),
                        "OPEN",
                        null
                ),
                UUID.randomUUID()
        ));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void cancelPlacement_blocksPrivateJdEnrollment() {
        UUID placementId = UUID.randomUUID();
        InternshipPlacement p = new InternshipPlacement();
        p.setId(placementId);
        p.setSource("PRIVATE_JD_ENROLL");
        p.setStatus(InternshipPlacement.Status.PLACED);
        when(placementRepository.findById(placementId)).thenReturn(Optional.of(p));

        ApiException ex = assertThrows(ApiException.class, () -> placementService.cancelPlacement(placementId, UUID.randomUUID()));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verify(placementRepository, never()).save(any());
    }

    @Test
    void unenrollInternalIoc_cancelsPlacementAndWithdrawsRecruitment() {
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        InternshipPlacement p = new InternshipPlacement();
        p.setId(UUID.randomUUID());
        p.setJobId(jobId);
        p.setUserId(userId);
        p.setSource("PRIVATE_JD_ENROLL");
        p.setStatus(InternshipPlacement.Status.PLACED);
        when(placementRepository.findFirstByJobIdAndUserIdAndStatus(jobId, userId, InternshipPlacement.Status.PLACED))
                .thenReturn(Optional.of(p));

        Recruitment r = new Recruitment();
        r.setId(UUID.randomUUID());
        r.setJob_id(jobId);
        r.setUser_id(userId);
        r.setStatus(RecruitmentStatus.HIRED);
        when(recruitmentRepository.findByJobIdAndUserIdOrderByUpdatedAtDesc(jobId, userId))
                .thenReturn(List.of(r));

        var res = placementService.unenrollInternalIoc(
                new InternshipPlacementService.InternalIocUnenrollRequest(jobId, userId, actorId, "Vi phạm nội quy"));

        assertTrue(res.placementCancelled());
        assertTrue(res.recruitmentWithdrawn());
        assertEquals(InternshipPlacement.Status.CANCELLED, p.getStatus());
        assertEquals(actorId, p.getCancelledBy());
        assertEquals(RecruitmentStatus.WITHDRAWN, r.getStatus());
        verify(placementRepository).save(p);
        verify(recruitmentRepository).save(r);
    }

    @Test
    void updateStatus_toClosed_notifiesMentorWithEvaluationReminderAndReleasesPlacements() {
        NotificationClient notificationClient = mock(NotificationClient.class);
        batchService.setPlacementRepository(placementRepository);
        batchService.setPlacementService(placementService);
        batchService.setNotificationClient(notificationClient);

        UUID batchId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        InternshipBatch batch = new InternshipBatch();
        batch.setId(batchId);
        batch.setBatchCode("IOC-2026-Q4");
        batch.setName("Đợt IOC Quý 4");
        batch.setStartDate(LocalDate.of(2026, 9, 1));
        batch.setEndDate(LocalDate.of(2026, 12, 1));
        batch.setStatus(InternshipBatch.Status.IN_PROGRESS);

        InternshipPlacement placed = new InternshipPlacement();
        placed.setId(UUID.randomUUID());
        placed.setBatchId("IOC-2026-Q4");
        placed.setUserId(candidateId);
        placed.setMentorId(mentorId);
        placed.setStatus(InternshipPlacement.Status.PLACED);

        when(batchRepository.findById(batchId)).thenReturn(Optional.of(batch));
        when(batchRepository.save(any(InternshipBatch.class))).thenAnswer(inv -> inv.getArgument(0));
        when(placementRepository.findByBatchIdAndStatus("IOC-2026-Q4", InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placed));
        when(placementRepository.findByBatchIdAndStatus("IOC-2026-Q4", InternshipPlacement.Status.COMPLETED))
                .thenReturn(List.of());

        var res = batchService.updateStatus(batchId, "CLOSED");

        assertEquals("CLOSED", res.status());
        assertEquals(InternshipPlacement.Status.COMPLETED, placed.getStatus());
        verify(notificationClient).sendNotification(
                eq(mentorId),
                eq("MENTOR"),
                eq("INTERNSHIP_PLACEMENT"),
                contains("chấm điểm"),
                contains("phiếu đánh giá"),
                eq("/mentor/evaluations"),
                any(),
                contains(":mentor:" + mentorId)
        );
    }
}
