package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.AiLog;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiLogRepository extends JpaRepository<AiLog, UUID>, JpaSpecificationExecutor<AiLog> {
    @Modifying
    @Query("DELETE FROM AiLog a WHERE a.createdAt < :cutoff")
    long deleteByCreatedAtBefore(@Param("cutoff") Instant cutoff);

    @Query("SELECT a.status, COUNT(a) FROM AiLog a WHERE a.createdAt >= :since GROUP BY a.status")
    List<Object[]> countByStatusSince(@Param("since") Instant since);
}
