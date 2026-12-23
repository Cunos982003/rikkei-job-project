package com.example.recruitment_service.dto;

import java.time.Instant;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewRoundScoreEdit;
import com.example.recruitment_service.enums.InterviewRoundResult;

public record InterviewRoundScoreEditResponse(
        UUID id,
        InterviewRoundResult previousResult,
        Integer previousScore,
        String previousNote,
        InterviewRoundResult newResult,
        Integer newScore,
        String newNote,
        String editReason,
        String editedByEmail,
        Instant createdAt) {

    public static InterviewRoundScoreEditResponse from(InterviewRoundScoreEdit entity) {
        return new InterviewRoundScoreEditResponse(
                entity.getId(),
                entity.getPreviousResult(),
                entity.getPreviousScore(),
                entity.getPreviousNote(),
                entity.getNewResult(),
                entity.getNewScore(),
                entity.getNewNote(),
                entity.getEditReason(),
                entity.getEditedByEmail(),
                entity.getCreatedAt());
    }
}
