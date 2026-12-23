package com.example.jobservice.auth.client;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AuthClient {

    AuthHrAccount createHrAccount(String email, String fullName, UUID companyId);

    AuthHrAccount lockHrAccount(UUID userId, String reason);

    AuthHrAccount unlockHrAccount(UUID userId);

    default AuthHrAccount getHrAccount(UUID userId) {
        return null;
    }

    void deleteHrAccount(UUID userId);

    List<AuthHrAccount> listHrAccounts(UUID companyId);

    Map<UUID, Long> countHrAccounts(Collection<UUID> companyIds);

    record AuthUserSummary(UUID id, String email, String fullName, String role) {}

    default List<AuthUserSummary> listMentors(String query) {
        return List.of();
    }

    default AuthUserSummary getUserById(UUID userId) {
        return null;
    }

    default List<UUID> listReviewerUserIds() {
        return Collections.emptyList();
    }
}

