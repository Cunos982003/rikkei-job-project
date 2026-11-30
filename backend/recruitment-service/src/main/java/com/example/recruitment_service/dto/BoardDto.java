package com.example.recruitment_service.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.enums.RecruitmentStatus;

public class BoardDto {
    // Column item
    public record BoardItem(
            UUID applicationId,
            String candidateName,
            Double matchScore,
            LocalDateTime appliedAt,
            LocalDateTime nextInterviewAt
    ) {}

    // Column
    public record BoardColumn(
            RecruitmentStatus status,
            String label,
            Long count,
            List<BoardItem> items
    ) {}

    // Response
    public record BoardResponse(
            UUID jobId,
            String jobTitle,
            List<BoardColumn> columns
    ) {}
}