package com.example.ai_career_service.repository;

import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.model.AiLog;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface AiLogRepository extends JpaRepository<AiLog, UUID>, JpaSpecificationExecutor<AiLog> {
    interface AiLogSummaryProjection {
        AiFeature getFeature();

        AiLogStatus getStatus();

        int getTokensIn();

        int getTokensOut();

        Instant getCreatedAt();
    }

    @Modifying
    @Query("DELETE FROM AiLog a WHERE a.createdAt < :cutoff")
    long deleteByCreatedAtBefore(@Param("cutoff") Instant cutoff);

    @Query("SELECT a.status, COUNT(a) FROM AiLog a WHERE a.createdAt >= :since GROUP BY a.status")
    List<Object[]> countByStatusSince(@Param("since") Instant since);

    @Query("SELECT a.feature AS feature, a.status AS status, a.tokensIn AS tokensIn, a.tokensOut AS tokensOut, a.createdAt AS createdAt "
            + "FROM AiLog a WHERE a.createdAt >= :start AND a.createdAt < :endExclusive")
    List<AiLogSummaryProjection> findSummaryBetween(
            @Param("start") Instant start,
            @Param("endExclusive") Instant endExclusive);

    @Query("SELECT a.feature, a.status, COUNT(a), COALESCE(SUM(a.tokensIn), 0), COALESCE(SUM(a.tokensOut), 0) "
            + "FROM AiLog a WHERE a.createdAt >= :start AND a.createdAt < :endExclusive "
            + "GROUP BY a.feature, a.status")
    List<Object[]> aggregateByFeatureAndStatus(
            @Param("start") Instant start,
            @Param("endExclusive") Instant endExclusive);

    @QueryHints(@QueryHint(name = "org.hibernate.fetchSize", value = "500"))
    @Query("SELECT a.createdAt AS createdAt, a.tokensIn AS tokensIn, a.tokensOut AS tokensOut "
            + "FROM AiLog a WHERE a.createdAt >= :start AND a.createdAt < :endExclusive")
    Stream<AiLogDailyBucketProjection> streamDailyBucketsBetween(
            @Param("start") Instant start,
            @Param("endExclusive") Instant endExclusive);

    interface AiLogDailyBucketProjection {
        Instant getCreatedAt();

        int getTokensIn();

        int getTokensOut();
    }
}
