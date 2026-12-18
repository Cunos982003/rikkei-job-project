package com.example.notificationservice.dto;

import jakarta.validation.constraints.Size;

public record MarkReadByContextRequest(
        @Size(max = 500) String path,
        @Size(max = 500) String search
) {
}
