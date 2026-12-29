package com.example.recruitment_service.dto;

import java.util.List;
import java.util.UUID;

public record RecruitmentReviewDetails(
        RecruitmentSummary recruitment,
        UUID candidateId,
        String candidateEmail,
        String coverLetter,
        String cvSnapshotUrl,
        Double score,
        List<InterviewRoundSummary> rounds,
        List<RecruitmentHistoryItem> history,
        OfferResponse offer,
        EmploymentRecordResponse employmentRecord,
        String jobStatus) {
    public RecruitmentReviewDetails(
            RecruitmentSummary recruitment,
            UUID candidateId,
            String candidateEmail,
            String coverLetter,
            String cvSnapshotUrl,
            Double score,
            List<InterviewRoundSummary> rounds,
            List<RecruitmentHistoryItem> history,
            OfferResponse offer,
            EmploymentRecordResponse employmentRecord) {
        this(recruitment, candidateId, candidateEmail, coverLetter, cvSnapshotUrl, score, rounds, history, offer, employmentRecord, null);
    }

    public RecruitmentReviewDetails(
            RecruitmentSummary recruitment,
            UUID candidateId,
            String candidateEmail,
            String coverLetter,
            String cvSnapshotUrl,
            Double score,
            List<InterviewRoundSummary> rounds,
            List<RecruitmentHistoryItem> history) {
        this(recruitment, candidateId, candidateEmail, coverLetter, cvSnapshotUrl, score, rounds, history, null, null, null);
    }
}
