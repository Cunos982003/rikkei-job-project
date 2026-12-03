package com.example.recruitment_service.integration;

import java.util.List;
import java.util.UUID;

public interface AuthHrClient {
    List<UUID> findActiveHrUserIdsByCompany(UUID companyId);
}
