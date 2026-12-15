package com.example.notificationservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder
public record UpdateEmailTemplateRequest(
        @NotBlank(message = "Subject không được để trống")
        @Size(max = 255, message = "Subject tối đa 255 ký tự")
        String subject,

        @NotBlank(message = "Body không được để trống")
        String body
) {}