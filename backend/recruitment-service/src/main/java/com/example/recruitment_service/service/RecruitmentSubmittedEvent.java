package com.example.recruitment_service.service;

import java.util.List;
import java.util.UUID;

public record RecruitmentSubmittedEvent(
        UUID recruitmentId,
        UUID jobId,
        UUID companyId,
        UUID candidateUserId,
        String candidateEmail,
        String companyName,
        List<String> hrEmails) {
    public RecruitmentSubmittedEvent(UUID recruitmentId, UUID jobId, List<String> hrEmails) {
        this(recruitmentId, jobId, null, null, null, null, hrEmails);
    }

    public RecruitmentSubmittedEvent(
            UUID recruitmentId,
            UUID jobId,
            UUID companyId,
            String candidateEmail,
            List<String> hrEmails) {
        this(recruitmentId, jobId, companyId, null, candidateEmail, null, hrEmails);
    }
}
