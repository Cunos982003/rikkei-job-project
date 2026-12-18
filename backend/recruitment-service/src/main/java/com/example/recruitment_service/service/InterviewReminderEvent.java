package com.example.recruitment_service.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InterviewReminderEvent(
        UUID scheduleId,
        UUID roundId,
        UUID candidateUserId,
        UUID companyId,
        String roundName,
        String milestone,
        String candidateEmail,
        List<String> hrRecipients,
        Instant startAt,
        Instant endAt,
        String meetUrl,
        boolean inAppOnly,
        boolean skipCandidateEmail) {
    public InterviewReminderEvent(
            UUID scheduleId,
            UUID roundId,
            UUID candidateUserId,
            UUID companyId,
            String roundName,
            String milestone,
            String candidateEmail,
            List<String> hrRecipients,
            Instant startAt,
            Instant endAt,
            String meetUrl) {
        this(scheduleId, roundId, candidateUserId, companyId, roundName, milestone,
                candidateEmail, hrRecipients, startAt, endAt, meetUrl, false, false);
    }

    public InterviewReminderEvent(
            UUID scheduleId,
            UUID roundId,
            String roundName,
            String milestone,
            String candidateEmail,
            List<String> hrRecipients,
            Instant startAt,
            Instant endAt,
            String meetUrl) {
        this(scheduleId, roundId, null, null, roundName, milestone,
                candidateEmail, hrRecipients, startAt, endAt, meetUrl, false, false);
    }
}
