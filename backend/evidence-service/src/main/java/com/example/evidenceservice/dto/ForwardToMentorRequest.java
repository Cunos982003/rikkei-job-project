package com.example.evidenceservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ForwardToMentorRequest(
        UUID mentorId,
        String mentorEmail,
        @NotBlank(message = "Ghi chú chuyển Mentor không được để trống")
        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String adminNote
) {}
