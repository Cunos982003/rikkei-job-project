package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.AiLog;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AiLogRepository extends JpaRepository<AiLog, UUID>, JpaSpecificationExecutor<AiLog> {
    long deleteByCreatedAtBefore(Instant cutoff);
}
