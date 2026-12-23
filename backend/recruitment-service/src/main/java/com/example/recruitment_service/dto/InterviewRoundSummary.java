package com.example.recruitment_service.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.service.RecruitmentService;

public record InterviewRoundSummary(
        UUID id,
        Integer roundNo,
        String name,
        String interviewerEmail,
        LocalDateTime scheduledAt,
        InterviewRoundResult result,
        Integer score,
        String note,
        List<InterviewSlotResponse> slots,
        InterviewScheduleResponse schedule,
        int scoreEditCount,
        int maxScoreEdits,
        boolean scoreLocked,
        List<InterviewRoundScoreEditResponse> scoreEditHistory) {

    public InterviewRoundSummary(
            UUID id,
            Integer roundNo,
            String name,
            String interviewerEmail,
            LocalDateTime scheduledAt,
            InterviewRoundResult result,
            Integer score,
            String note) {
        this(id, roundNo, name, interviewerEmail, scheduledAt, result, score, note,
                List.of(), null, 0, RecruitmentService.MAX_SCORE_EDITS, false, List.of());
    }

    public InterviewRoundSummary(
            UUID id,
            Integer roundNo,
            String name,
            String interviewerEmail,
            LocalDateTime scheduledAt,
            InterviewRoundResult result,
            Integer score,
            String note,
            List<InterviewSlotResponse> slots,
            InterviewScheduleResponse schedule) {
        this(id, roundNo, name, interviewerEmail, scheduledAt, result, score, note,
                slots, schedule, 0, RecruitmentService.MAX_SCORE_EDITS, false, List.of());
    }

    public static InterviewRoundSummary from(InterviewRound round) {
        return from(round, List.of(), null, List.of());
    }

    public static InterviewRoundSummary from(
            InterviewRound round,
            List<InterviewSlotResponse> slots,
            InterviewScheduleResponse schedule) {
        return from(round, slots, schedule, List.of());
    }

    public static InterviewRoundSummary from(
            InterviewRound round,
            List<InterviewSlotResponse> slots,
            InterviewScheduleResponse schedule,
            List<InterviewRoundScoreEditResponse> scoreEditHistory) {
        int editCount = round.getScoreEditCount() != null ? round.getScoreEditCount() : 0;
        boolean locked = editCount >= RecruitmentService.MAX_SCORE_EDITS;
        return new InterviewRoundSummary(
                round.getId(),
                round.getRoundNo(),
                round.getName(),
                round.getInterviewerEmail(),
                round.getScheduledAt(),
                round.getResult(),
                round.getScore(),
                round.getNote(),
                slots != null ? slots : List.of(),
                schedule,
                editCount,
                RecruitmentService.MAX_SCORE_EDITS,
                locked,
                scoreEditHistory != null ? scoreEditHistory : List.of());
    }
}
