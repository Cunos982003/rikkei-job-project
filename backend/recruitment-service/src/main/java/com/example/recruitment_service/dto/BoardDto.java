package com.example.recruitment_service.dto;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.enums.RecruitmentStatus;

public class BoardDto {

    public record BoardCardDto(
            UUID applicationId,
            String candidateName,
            String candidateEmail,
            Integer matchScore,
            LocalDateTime appliedAt,
            Instant nextInterviewAt,
            UUID candidateId,
            UUID cvId
    ) {}

    public record BoardColumnDto(
            RecruitmentStatus status,
            int count,
            List<BoardCardDto> items
    ) {}

    public record BoardResponseDto(
            List<BoardColumnDto> columns,
            UUID jobId,
            String jobTitle
    ) {}

    public record TransitionRequestDto(
            RecruitmentStatus newStatus,
            String reason
    ) {}

    public interface ApplicationBoardProjection {
        UUID getId();
        String getCandidateName();
        String getCandidateEmail();
        Integer getMatchScore();
        LocalDateTime getAppliedAt();
        Instant getNextInterviewAt();
        Integer getStatus();
        UUID getCandidateId();
        UUID getCvId();
    }
}