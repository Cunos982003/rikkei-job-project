package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.enums.InterviewScheduleStatus;

public record InterviewRoomAccessResponse(
        UUID scheduleId,
        UUID roundId,
        UUID recruitmentId,
        Integer roundNo,
        String roundName,
        String candidateEmail,
        String interviewerEmail,
        Instant startAt,
        Instant endAt,
        InterviewScheduleStatus status,
        String roleInRoom,
        String displayName,
        String meetUrl,
        String wsPath,
        String roomToken,
        List<IceServerConfig> iceServers) {

    public record IceServerConfig(
            List<String> urls,
            String username,
            String credential) {
    }
}
