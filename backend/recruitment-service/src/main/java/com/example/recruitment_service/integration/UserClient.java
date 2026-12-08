package com.example.recruitment_service.integration;

import java.util.Map;
import java.util.UUID;

public interface UserClient {
    /**
     * Fetch user display names for multiple user IDs.
     * Returns a map of userId -> fullName (or email if name not available).
     */
    Map<UUID, String> getUserNamesByIds(Iterable<UUID> userIds);

    /**
     * Fetch user email for a single user ID.
     */
    String getUserEmailById(UUID userId);
}