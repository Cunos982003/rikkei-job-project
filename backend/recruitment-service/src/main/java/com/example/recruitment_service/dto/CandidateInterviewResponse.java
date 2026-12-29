package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.RecruitmentStatus;

public record CandidateInterviewResponse(
        UUID roundId,
        UUID recruitmentId,
        UUID jobId,
        UUID companyId,
        Integer roundNo,
        String roundName,
        String interviewerEmail,
        InterviewRoundResult result,
        Integer score,
        String note,
        RecruitmentStatus applicationStatus,
        Instant slotsResponseDeadline,
        int interviewExpiredCount,
        List<InterviewSlotResponse> slots,
        InterviewScheduleResponse schedule,
        String jobStatus) {
    public CandidateInterviewResponse(
            UUID roundId,
            UUID recruitmentId,
            UUID jobId,
            UUID companyId,
            Integer roundNo,
            String roundName,
            String interviewerEmail,
            InterviewRoundResult result,
            Integer score,
            String note,
            RecruitmentStatus applicationStatus,
            Instant slotsResponseDeadline,
            int interviewExpiredCount,
            List<InterviewSlotResponse> slots,
            InterviewScheduleResponse schedule) {
        this(roundId, recruitmentId, jobId, companyId, roundNo, roundName, interviewerEmail, result, score, note,
                applicationStatus, slotsResponseDeadline, interviewExpiredCount, slots, schedule, null);
    }
}
