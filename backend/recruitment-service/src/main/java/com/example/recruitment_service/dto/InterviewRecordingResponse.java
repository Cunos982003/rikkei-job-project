package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewRecordingStatus;

public record InterviewRecordingResponse(
        UUID scheduleId,
        InterviewRecordingStatus recordingStatus,
        Integer recordingDurationSeconds,
        Long recordingSizeBytes,
        Instant recordedAt,
        Integer uploadedSegmentsCount) {
}
