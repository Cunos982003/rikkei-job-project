package com.example.recruitment_service.dto;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewInvitationStatus;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;

public record CompanyInterviewInvitationResponse(
        UUID roundId,
        UUID recruitmentId,
        UUID jobId,
        UUID candidateId,
        String candidateEmail,
        RecruitmentStatus applicationStatus,
        Integer roundNo,
        String roundName,
        String interviewerEmail,
        InterviewInvitationStatus invitationStatus,
        Instant sentAt,
        Instant slotsResponseDeadline,
        int interviewExpiredCount,
        int totalSlotsCount,
        int openSlotsCount,
        List<InterviewSlotResponse> slots,
        InterviewScheduleResponse schedule,
        String jobStatus) {

    public CompanyInterviewInvitationResponse(
            UUID roundId,
            UUID recruitmentId,
            UUID jobId,
            UUID candidateId,
            String candidateEmail,
            RecruitmentStatus applicationStatus,
            Integer roundNo,
            String roundName,
            String interviewerEmail,
            InterviewInvitationStatus invitationStatus,
            Instant sentAt,
            Instant slotsResponseDeadline,
            int interviewExpiredCount,
            int totalSlotsCount,
            int openSlotsCount,
            List<InterviewSlotResponse> slots,
            InterviewScheduleResponse schedule) {
        this(roundId, recruitmentId, jobId, candidateId, candidateEmail, applicationStatus,
                roundNo, roundName, interviewerEmail, invitationStatus, sentAt, slotsResponseDeadline,
                interviewExpiredCount, totalSlotsCount, openSlotsCount, slots, schedule, null);
    }

    public static CompanyInterviewInvitationResponse from(
            InterviewRound round,
            List<InterviewSlot> roundSlots,
            InterviewSchedule bestSchedule,
            Instant now) {
        return from(round, roundSlots, bestSchedule, now, null);
    }

    public static CompanyInterviewInvitationResponse from(
            InterviewRound round,
            List<InterviewSlot> roundSlots,
            InterviewSchedule bestSchedule,
            Instant now,
            String jobStatus) {
        Recruitment recruitment = round.getRecruitment();
        Instant responseDeadline = round.getSlotsResponseDeadline();
        InterviewInvitationStatus status = resolveStatus(roundSlots, responseDeadline, bestSchedule, now);

        Instant sentAt = roundSlots.stream()
                .map(InterviewSlot::getCreatedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElseGet(() -> round.getCreatedAt() != null
                        ? round.getCreatedAt().toInstant(ZoneOffset.UTC)
                        : null);

        int openCount = (int) roundSlots.stream()
                .filter(slot -> isSlotValidOpen(slot, responseDeadline, now))
                .count();

        InterviewScheduleResponse scheduleResponse =
                (status == InterviewInvitationStatus.SCHEDULED || status == InterviewInvitationStatus.DONE)
                        && bestSchedule != null
                        ? InterviewScheduleResponse.from(bestSchedule)
                        : null;

        return new CompanyInterviewInvitationResponse(
                round.getId(),
                recruitment.getId(),
                recruitment.getJob_id(),
                recruitment.getUser_id(),
                recruitment.getCandidate_email(),
                recruitment.getStatus(),
                round.getRoundNo(),
                round.getName(),
                round.getInterviewerEmail(),
                status,
                sentAt,
                responseDeadline,
                recruitment.getInterviewExpiredCount(),
                roundSlots.size(),
                openCount,
                roundSlots.stream().map(InterviewSlotResponse::from).toList(),
                scheduleResponse,
                jobStatus);
    }

    public static boolean isSlotValidOpen(
            InterviewSlot slot,
            Instant responseDeadline,
            Instant now) {
        if (slot.getStatus() != InterviewSlotStatus.OPEN) {
            return false;
        }
        if (!slot.getStartAt().isAfter(now)) {
            return false;
        }
        return responseDeadline == null || responseDeadline.isAfter(now);
    }

    private static InterviewInvitationStatus resolveStatus(
            List<InterviewSlot> roundSlots,
            Instant responseDeadline,
            InterviewSchedule bestSchedule,
            Instant now) {
        if (bestSchedule != null && bestSchedule.getStatus() == InterviewScheduleStatus.SCHEDULED) {
            return InterviewInvitationStatus.SCHEDULED;
        }
        boolean hasValidOpen = roundSlots.stream()
                .anyMatch(slot -> isSlotValidOpen(slot, responseDeadline, now));
        if (hasValidOpen) {
            return InterviewInvitationStatus.PENDING_CANDIDATE;
        }
        boolean hasOpenOrExpired = roundSlots.stream()
                .anyMatch(slot -> slot.getStatus() == InterviewSlotStatus.OPEN
                        || slot.getStatus() == InterviewSlotStatus.EXPIRED);
        if (hasOpenOrExpired) {
            return InterviewInvitationStatus.EXPIRED;
        }
        if (bestSchedule != null && bestSchedule.getStatus() == InterviewScheduleStatus.DONE) {
            return InterviewInvitationStatus.DONE;
        }
        return InterviewInvitationStatus.CANCELLED;
    }
}
