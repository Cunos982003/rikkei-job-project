package com.example.jobservice.invitation.client;

import java.util.*;

public interface RecruitmentSyncClient {
    Set<UUID> appliedJobIds(String authorization);

    default Map<UUID, String> getApplicationStatusesByJob(UUID jobId, Collection<UUID> userIds) {
        return Collections.emptyMap();
    }
}

