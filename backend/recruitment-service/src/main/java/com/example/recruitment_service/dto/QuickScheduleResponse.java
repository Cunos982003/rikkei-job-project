package com.example.recruitment_service.dto;

import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.enums.RecruitmentStatus;

public record QuickScheduleResponse(
        UUID applicationId,
        RecruitmentStatus applicationStatus,
        InterviewRoundSummary round,
        List<InterviewSlotResponse> slots) {
}
