package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.ApplyRequest;
import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InterviewRecordingRepository;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.storage.CvSnapshotStorage;
import com.example.recruitment_service.websocket.InterviewRoomHandshakeInterceptor;
import com.example.recruitment_service.websocket.InterviewRoomSignalingHandler;
import com.example.recruitment_service.websocket.WebSocketConfig;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecruitmentStage3FixesTest {

    @Test
    void rec04_recruitBlocksDirectApplyToPrivateJobAndForwardsAuthorization() {
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        RecruitmentStatusHistoryRepository historyRepo = mock(RecruitmentStatusHistoryRepository.class);
        InterviewRoundRepository roundRepo = mock(InterviewRoundRepository.class);
        JobServiceClient jobClient = mock(JobServiceClient.class);
        AiCareerServiceClient aiClient = mock(AiCareerServiceClient.class);
        CvServiceClient cvClient = mock(CvServiceClient.class);
        CvSnapshotStorage storage = mock(CvSnapshotStorage.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        RecruitmentService service = new RecruitmentService(
                recruitmentRepo, historyRepo, roundRepo, new RecruitmentTransitionPolicy(),
                jobClient, aiClient, cvClient, storage, publisher);

        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserPrincipal candidate = new UserPrincipal(userId, "CANDIDATE", null, "cand@rikkei.vn");
        when(jobClient.getJob(jobId, userId.toString(), "CANDIDATE", "Bearer cand-jwt"))
                .thenReturn(new JobServiceClient.JobDetails(
                        "APPROVED", Instant.now().plusSeconds(3600), UUID.randomUUID(),
                        List.of(), "Rikkeisoft", "Private IOC JD", "INTERNSHIP", "PRIVATE"));

        assertThatThrownBy(() -> service.recruit(
                jobId, new ApplyRequest(null, "hi"), candidate, "Bearer cand-jwt", userId.toString(), "CANDIDATE"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(api.getCode()).isEqualTo("PRIVATE_JOB_DIRECT_APPLY_FORBIDDEN");
                });
        verify(recruitmentRepo, never()).save(any());
    }

    @Test
    void rec05_recoverStaleProcessingAndUploadSegmentConflict(@TempDir Path tempDir) {
        InterviewScheduleRepository scheduleRepo = mock(InterviewScheduleRepository.class);
        InterviewRecordingRepository recordingRepo = mock(InterviewRecordingRepository.class);
        InterviewRoomTokenService tokenService = mock(InterviewRoomTokenService.class);

        InterviewRecordingService service = new InterviewRecordingService(
                scheduleRepo, recordingRepo, tokenService, tempDir.toString(), "ffmpeg",
                Clock.fixed(Instant.parse("2026-12-18T12:00:00Z"), ZoneOffset.UTC));

        UUID companyId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        Recruitment rec = new Recruitment();
        rec.setId(UUID.randomUUID());
        rec.setCompany_id(companyId);
        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setRecruitment(rec);
        InterviewSchedule stuck = new InterviewSchedule();
        stuck.setId(scheduleId);
        stuck.setRound(round);
        stuck.setRecordingStatus(InterviewRecordingStatus.PROCESSING);

        // uploadSegment must return 409 CONFLICT when PROCESSING
        when(scheduleRepo.findWithDetailsById(scheduleId)).thenReturn(Optional.of(stuck));
        UserPrincipal hr = new UserPrincipal(UUID.randomUUID(), "HR", companyId, "hr@rikkei.vn");
        MockMultipartFile file = new MockMultipartFile("file", "seg.webm", "video/webm", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> service.uploadSegment(scheduleId, 0, file, hr))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        // recoverStaleProcessingRecordings must actually process PROCESSING schedules (mark FAILED when no segments/file)
        when(scheduleRepo.findByRecordingStatus(InterviewRecordingStatus.PROCESSING)).thenReturn(List.of(stuck));
        service.recoverStaleProcessingRecordings();
        assertThat(stuck.getRecordingStatus()).isEqualTo(InterviewRecordingStatus.FAILED);
        verify(scheduleRepo).save(stuck);
    }

    @Test
    void rec06_and_rec07_rejectRequiresNoteCancelsOpenInterviewsAndRecordsRound() {
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        RecruitmentStatusHistoryRepository historyRepo = mock(RecruitmentStatusHistoryRepository.class);
        InterviewRoundRepository roundRepo = mock(InterviewRoundRepository.class);
        InterviewSlotRepository slotRepo = mock(InterviewSlotRepository.class);
        InterviewScheduleRepository scheduleRepo = mock(InterviewScheduleRepository.class);
        OfferRepository offerRepo = mock(OfferRepository.class);
        EmploymentRecordRepository empRepo = mock(EmploymentRecordRepository.class);
        JobServiceClient jobClient = mock(JobServiceClient.class);
        AiCareerServiceClient aiClient = mock(AiCareerServiceClient.class);
        CvServiceClient cvClient = mock(CvServiceClient.class);
        CvSnapshotStorage storage = mock(CvSnapshotStorage.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        InterviewRoomSignalingHandler signalingHandler = mock(InterviewRoomSignalingHandler.class);

        RecruitmentService service = new RecruitmentService(
                recruitmentRepo, historyRepo, roundRepo, slotRepo, scheduleRepo, offerRepo, empRepo,
                new RecruitmentTransitionPolicy(), jobClient, aiClient, cvClient, storage, publisher, null);
        service.setSignalingHandler(signalingHandler);

        UUID recId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(hrId, "HR", companyId, "hr@rikkei.vn");

        Recruitment rec = new Recruitment();
        rec.setId(recId);
        rec.setJob_id(jobId);
        rec.setCompany_id(companyId);
        rec.setUser_id(UUID.randomUUID());
        rec.setCandidate_email("cand@rikkei.vn");
        rec.setStatus(RecruitmentStatus.INTERVIEW);

        when(recruitmentRepo.findById(recId)).thenReturn(Optional.of(rec));
        when(recruitmentRepo.findByIdForUpdate(recId)).thenReturn(Optional.of(rec));
        when(recruitmentRepo.save(any(Recruitment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobClient.getJob(jobId, hrId.toString(), "HR"))
                .thenReturn(new JobServiceClient.JobDetails("APPROVED", Instant.now().plusSeconds(3600), companyId, List.of()));

        // Blank note when REJECTED -> 400 BAD_REQUEST
        assertThatThrownBy(() -> service.transition(
                recId, new TransitionRequest(RecruitmentStatus.REJECTED, "  "), hr, "Bearer t", hrId.toString(), "HR"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(api.getCode()).isEqualTo("REJECTION_REASON_REQUIRED");
                });

        // With note -> cancels open SCHEDULED interview, expires PICKED slot, closes WS room, and records round label
        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setRoundNo(2);
        round.setName("Phỏng vấn kỹ thuật");
        when(roundRepo.findByRecruitment_IdOrderByRoundNoAsc(recId)).thenReturn(List.of(round));

        InterviewSlot slot = new InterviewSlot();
        slot.setId(UUID.randomUUID());
        slot.setStatus(InterviewSlotStatus.PICKED);

        UUID scheduleId = UUID.randomUUID();
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(scheduleId);
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        when(scheduleRepo.findScheduledByRecruitmentId(recId)).thenReturn(List.of(schedule));

        service.transition(
                recId, new TransitionRequest(RecruitmentStatus.REJECTED, "Chưa đáp ứng Java Core"), hr, "Bearer t", hrId.toString(), "HR");

        assertThat(schedule.getStatus()).isEqualTo(InterviewScheduleStatus.CANCELLED);
        assertThat(slot.getStatus()).isEqualTo(InterviewSlotStatus.EXPIRED);
        verify(scheduleRepo).saveAll(List.of(schedule));
        verify(slotRepo).saveAll(List.of(slot));
        verify(signalingHandler).closeRoom(eq(scheduleId), any());

        ArgumentCaptor<RecruitmentStatusHistory> historyCaptor = ArgumentCaptor.forClass(RecruitmentStatusHistory.class);
        verify(historyRepo).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getNote()).contains("[Vòng: Vòng 2 - Phỏng vấn kỹ thuật] Chưa đáp ứng Java Core");
    }

    @Test
    void webSocketContainerConfigAllowsLargeMultiTrackWebRtcSdpMessages() {
        ServerContainer serverContainer = mock(ServerContainer.class);
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getAttribute("jakarta.websocket.server.ServerContainer")).thenReturn(serverContainer);

        assertThat(WebSocketConfig.configureServerContainer(servletContext)).isTrue();
        verify(serverContainer).setDefaultMaxTextMessageBufferSize(256 * 1024);
        verify(serverContainer).setDefaultMaxBinaryMessageBufferSize(256 * 1024);
    }
}
