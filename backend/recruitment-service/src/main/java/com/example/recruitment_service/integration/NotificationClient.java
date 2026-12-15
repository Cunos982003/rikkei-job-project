package com.example.recruitment_service.integration;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface NotificationClient {
    void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata);

    default void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
        sendNotification(userId, recipientRole, type, title, body, actionUrl, metadata);
    }

    default Optional<RenderedEmailTemplate> renderEmailTemplate(String code, Map<String, String> variables) {
        return Optional.empty();
    }

    record RenderedEmailTemplate(String subject, String body) {
    }
}
