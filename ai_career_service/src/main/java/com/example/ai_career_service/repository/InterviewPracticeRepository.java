package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.InterviewPractice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InterviewPracticeRepository extends JpaRepository<InterviewPractice, UUID> {
    List<InterviewPractice> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<InterviewPractice> findByIdAndUserId(UUID id, UUID userId);
    long countByUserId(UUID userId);
    long countByUserIdAndCreatedAtGreaterThanEqual(UUID userId, Instant createdAt);
}
