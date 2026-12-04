package com.example.recruitment_service.integration;

import java.util.Map;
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
}
