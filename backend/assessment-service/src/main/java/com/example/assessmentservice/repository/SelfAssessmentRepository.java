package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.SelfAssessment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SelfAssessmentRepository extends JpaRepository<SelfAssessment, UUID> {

    Optional<SelfAssessment> findTopByUserIdOrderBySubmittedAtDesc(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sa FROM SelfAssessment sa WHERE sa.userId = :userId ORDER BY sa.submittedAt DESC LIMIT 1")
    Optional<SelfAssessment> findLatestForUpdate(@Param("userId") UUID userId);

    boolean existsByTemplateId(UUID templateId);
}
