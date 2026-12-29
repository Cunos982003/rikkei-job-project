package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.enums.InterviewRecordingStatus;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.service.RecruitmentService;

public record CompanyInterviewResponse(
        UUID scheduleId,
        UUID roundId,
        UUID recruitmentId,
        UUID jobId,
        UUID candidateId,
        String candidateEmail,
        Integer roundNo,
        String roundName,
        String interviewerEmail,
        Instant startAt,
        Instant endAt,
        String meetUrl,
        InterviewScheduleStatus status,
        Instant reminded24hAt,
        Instant reminded1hAt,
        InterviewRoundResult roundResult,
        Integer roundScore,
        String roundNote,
        InterviewRecordingStatus recordingStatus,
        Integer recordingDurationSeconds,
        Long recordingSizeBytes,
        Instant recordedAt,
        int roundScoreEditCount,
        int maxRoundScoreEdits,
        boolean roundScoreLocked,
        String recruitmentStatus,
        String jobStatus) {

    public CompanyInterviewResponse(
            UUID scheduleId,
            UUID roundId,
            UUID recruitmentId,
            UUID jobId,
            UUID candidateId,
            String candidateEmail,
            Integer roundNo,
            String roundName,
            String interviewerEmail,
            Instant startAt,
            Instant endAt,
            String meetUrl,
            InterviewScheduleStatus status,
            Instant reminded24hAt,
            Instant reminded1hAt,
            InterviewRoundResult roundResult,
            Integer roundScore,
            String roundNote,
            InterviewRecordingStatus recordingStatus,
            Integer recordingDurationSeconds,
            Long recordingSizeBytes,
            Instant recordedAt,
            int roundScoreEditCount,
            int maxRoundScoreEdits,
            boolean roundScoreLocked,
            String recruitmentStatus) {
        this(scheduleId, roundId, recruitmentId, jobId, candidateId, candidateEmail,
                roundNo, roundName, interviewerEmail, startAt, endAt, meetUrl, status,
                reminded24hAt, reminded1hAt, roundResult, roundScore, roundNote,
                recordingStatus, recordingDurationSeconds, recordingSizeBytes, recordedAt,
                roundScoreEditCount, maxRoundScoreEdits, roundScoreLocked, recruitmentStatus, null);
    }

    public static CompanyInterviewResponse from(InterviewSchedule schedule) {
        return from(schedule, null);
    }

    public static CompanyInterviewResponse from(InterviewSchedule schedule, String jobStatus) {
        var round = schedule.getRound();
        var recruitment = round.getRecruitment();
        var slot = schedule.getSlot();
        int editCount = round.getScoreEditCount() != null ? round.getScoreEditCount() : 0;
        String recStatus = recruitment.getStatus() != null ? recruitment.getStatus().name() : null;
        boolean locked = editCount >= RecruitmentService.MAX_SCORE_EDITS
                || (recruitment.getStatus() != null && recruitment.getStatus() != RecruitmentStatus.INTERVIEW);
        return new CompanyInterviewResponse(
                schedule.getId(),
                round.getId(),
                recruitment.getId(),
                recruitment.getJob_id(),
                recruitment.getUser_id(),
                recruitment.getCandidate_email(),
                round.getRoundNo(),
                round.getName(),
                round.getInterviewerEmail(),
                slot.getStartAt(),
                slot.getEndAt(),
                schedule.getMeetUrl(),
                schedule.getStatus(),
                schedule.getReminded24hAt(),
                schedule.getReminded1hAt(),
                round.getResult(),
                round.getScore(),
                round.getNote(),
                schedule.getRecordingStatus() != null ? schedule.getRecordingStatus() : InterviewRecordingStatus.NONE,
                schedule.getRecordingDurationSeconds(),
                schedule.getRecordingSizeBytes(),
                schedule.getRecordedAt(),
                editCount,
                RecruitmentService.MAX_SCORE_EDITS,
                locked,
                recStatus,
                jobStatus);
    }
}
