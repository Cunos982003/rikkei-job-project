package com.example.recruitment_service.dto;

import com.example.recruitment_service.enums.RecruitmentStatus;
import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TransitionRequest(
        @NotNull RecruitmentStatus toStatus,
        @JsonAlias("reason") @Size(max = 1000) String note,
        @Size(max = 100) String rejectedRound) {

    public TransitionRequest(RecruitmentStatus toStatus, String note) {
        this(toStatus, note, null);
    }
}
