package com.example.recruitment_service.integration;

import java.util.List;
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

    default void sendNotificationsBatch(List<BatchNotificationItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (BatchNotificationItem item : items) {
            if (item == null || item.userId() == null) {
                continue;
            }
            if (item.idempotencyKey() != null && !item.idempotencyKey().isBlank()) {
                sendNotification(
                        item.userId(),
                        item.recipientRole(),
                        item.type(),
                        item.title(),
                        item.body(),
                        item.actionUrl(),
                        item.metadata(),
                        item.idempotencyKey());
            } else {
                sendNotification(
                        item.userId(),
                        item.recipientRole(),
                        item.type(),
                        item.title(),
                        item.body(),
                        item.actionUrl(),
                        item.metadata());
            }
        }
    }

    default Optional<RenderedEmailTemplate> renderEmailTemplate(String code, Map<String, String> variables) {
        return Optional.empty();
    }

    record BatchNotificationItem(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
    }

    record RenderedEmailTemplate(String subject, String body) {
    }
}
