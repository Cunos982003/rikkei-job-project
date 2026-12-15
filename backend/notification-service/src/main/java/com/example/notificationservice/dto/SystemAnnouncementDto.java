package com.example.notificationservice.dto;

import com.example.notificationservice.entity.SystemAnnouncement;
import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.UUID;

@Builder
public record SystemAnnouncementDto(
        UUID id,
        String title,
        String content,
        String targetRoles,
        UUID createdBy,
        OffsetDateTime createdAt,
        Integer recipientCount,
        String status,
        OffsetDateTime sentAt,
        OffsetDateTime completedAt,
        String errorMessage
) {
    public static SystemAnnouncementDto from(SystemAnnouncement announcement) {
        return SystemAnnouncementDto.builder()
                .id(announcement.getId())
                .title(announcement.getTitle())
                .content(announcement.getContent())
                .targetRoles(announcement.getTargetRoles())
                .createdBy(announcement.getCreatedBy())
                .createdAt(announcement.getCreatedAt())
                .recipientCount(announcement.getRecipientCount())
                .status(announcement.getStatus() != null ? announcement.getStatus().name() : null)
                .sentAt(announcement.getSentAt())
                .completedAt(announcement.getCompletedAt())
                .errorMessage(announcement.getErrorMessage())
                .build();
    }
}