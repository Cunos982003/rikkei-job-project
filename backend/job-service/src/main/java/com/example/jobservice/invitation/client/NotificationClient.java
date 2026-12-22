package com.example.jobservice.invitation.client;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface NotificationClient {
    void sendJobInvitation(UUID candidateId, UUID invitationId, UUID jobId, String companyName, String jobTitle);

    default Set<UUID> getOnlineUserIds(Collection<UUID> userIds) {
        return Collections.emptySet();
    }

    default void sendSystemNotification(
            UUID userId,
            String title,
            String body,
            String actionUrl,
            Map<String, Object> metadata) {
        // optional no-op for legacy test doubles
    }

    default void sendJobPendingNotification(UUID recipientId, UUID jobId, String companyName, String jobTitle) {
        // optional no-op for legacy test doubles
    }

    default void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, Object> metadata,
            String idempotencyKey) {
        // optional no-op for legacy test doubles
    }
}

