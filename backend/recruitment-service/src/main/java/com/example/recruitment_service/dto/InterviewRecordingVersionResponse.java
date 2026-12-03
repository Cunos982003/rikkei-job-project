package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewRecording;

public record InterviewRecordingVersionResponse(
        UUID id,
        UUID scheduleId,
        Integer versionNo,
        Integer durationSeconds,
        Long sizeBytes,
        Instant recordedAt) {

    public static InterviewRecordingVersionResponse from(InterviewRecording rec) {
        return new InterviewRecordingVersionResponse(
                rec.getId(),
                rec.getSchedule().getId(),
                rec.getVersionNo(),
                rec.getDurationSeconds(),
                rec.getSizeBytes(),
                rec.getRecordedAt());
    }
}
