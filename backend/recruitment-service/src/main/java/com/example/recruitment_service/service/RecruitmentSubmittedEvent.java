package com.example.recruitment_service.service;

import java.util.List;
import java.util.UUID;

public record RecruitmentSubmittedEvent(
        UUID recruitmentId,
        UUID jobId,
        UUID companyId,
        String candidateEmail,
        List<String> hrEmails) {
    public RecruitmentSubmittedEvent(UUID recruitmentId, UUID jobId, List<String> hrEmails) {
        this(recruitmentId, jobId, null, null, hrEmails);
    }
}
