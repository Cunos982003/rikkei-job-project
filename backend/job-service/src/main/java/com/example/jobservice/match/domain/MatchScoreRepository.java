package com.example.jobservice.match.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface MatchScoreRepository extends JpaRepository<MatchScore, MatchScoreId> {

    @Modifying
    @Query("update MatchScore m set m.stale = true where m.jobId = :jobId")
    int markStaleByJobId(@Param("jobId") UUID jobId);

    Page<MatchScore> findByJobIdOrderByScoreDesc(UUID jobId, Pageable pageable);

    @Query("SELECT m FROM MatchScore m WHERE m.jobId = :jobId AND m.stale = false ORDER BY m.score DESC")
    Page<MatchScore> findFreshByJobId(@Param("jobId") UUID jobId, Pageable pageable);

    @Query("SELECT m.userId FROM MatchScore m WHERE m.jobId = :jobId AND m.stale = false")
    List<UUID> findFreshUserIdsByJobId(@Param("jobId") UUID jobId);

    List<MatchScore> findByJobId(UUID jobId);
}

