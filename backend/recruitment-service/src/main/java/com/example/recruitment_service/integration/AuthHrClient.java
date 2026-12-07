package com.example.recruitment_service.integration;

import java.util.List;
import java.util.UUID;

public interface AuthHrClient {
    record HrAccount(UUID id, String email) {
    }

    List<UUID> findActiveHrUserIdsByCompany(UUID companyId);

    default List<HrAccount> findActiveHrAccountsByCompany(UUID companyId) {
        return findActiveHrUserIdsByCompany(companyId).stream()
                .map(id -> new HrAccount(id, null))
                .toList();
    }
}
