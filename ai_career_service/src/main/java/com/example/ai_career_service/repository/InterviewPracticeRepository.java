package com.example.ai_career_service.repository;

import com.example.ai_career_service.enums.PracticeStatus;
import com.example.ai_career_service.model.InterviewPractice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface InterviewPracticeRepository extends JpaRepository<InterviewPractice, UUID> {
    List<InterviewPractice> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<InterviewPractice> findByIdAndUserId(UUID id, UUID userId);
    long countByUserId(UUID userId);
    long countByUserIdAndCreatedAtGreaterThanEqual(UUID userId, Instant createdAt);

    @Modifying
    @Query("UPDATE InterviewPractice p SET p.status = :doneStatus, p.overallScore = :overallScore, p.summary = :summary "
            + "WHERE p.id = :id AND p.userId = :userId AND p.status = :inProgressStatus")
    int markDoneIfInProgress(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("inProgressStatus") PracticeStatus inProgressStatus,
            @Param("doneStatus") PracticeStatus doneStatus,
            @Param("overallScore") Double overallScore,
            @Param("summary") String summary);
}
