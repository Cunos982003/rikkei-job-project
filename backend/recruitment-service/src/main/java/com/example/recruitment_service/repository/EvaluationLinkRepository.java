package com.example.recruitment_service.repository;

import com.example.recruitment_service.entity.EvaluationLink;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EvaluationLinkRepository extends JpaRepository<EvaluationLink, UUID> {
    Optional<EvaluationLink> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE EvaluationLink e SET e.usedAt = :usedAt WHERE e.id = :id AND e.usedAt IS NULL")
    int claimUnusedLink(@Param("id") UUID id, @Param("usedAt") Instant usedAt);

    @Modifying
    @Query("UPDATE EvaluationLink e SET e.usedAt = NULL WHERE e.id = :id")
    int resetUsedAt(@Param("id") UUID id);

    @Modifying
    @Query("UPDATE EvaluationLink e SET e.evaluationId = :evaluationId WHERE e.id = :id")
    int updateEvaluationId(@Param("id") UUID id, @Param("evaluationId") UUID evaluationId);
}