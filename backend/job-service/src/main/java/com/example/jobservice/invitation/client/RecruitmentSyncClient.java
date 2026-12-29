package com.example.jobservice.invitation.client;

import java.util.*;

public interface RecruitmentSyncClient {
    Set<UUID> appliedJobIds(String authorization);

    default Map<UUID, String> getApplicationStatusesByJob(UUID jobId, Collection<UUID> userIds) {
        return Collections.emptyMap();
    }

    default void notifyJobClosed(UUID jobId, String jobTitle, String reason) {
        // optional no-op for legacy test doubles
    }
}

