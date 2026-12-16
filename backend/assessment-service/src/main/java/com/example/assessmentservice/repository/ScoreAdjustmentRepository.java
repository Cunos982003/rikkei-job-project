package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.ScoreAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScoreAdjustmentRepository extends JpaRepository<ScoreAdjustment, UUID> {
    Optional<ScoreAdjustment> findByUserIdAndSkillIdAndRemovedAtIsNull(UUID userId, UUID skillId);
    List<ScoreAdjustment> findByUserIdAndRemovedAtIsNull(UUID userId);
    List<ScoreAdjustment> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
