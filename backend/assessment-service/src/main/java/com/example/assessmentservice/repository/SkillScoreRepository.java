package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.entity.SkillScoreId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SkillScoreRepository extends JpaRepository<SkillScore, SkillScoreId> {
    List<SkillScore> findByUserId(UUID userId);
    List<SkillScore> findByUserIdIn(List<UUID> userIds);
    Optional<SkillScore> findByUserIdAndSkillId(UUID userId, UUID skillId);

    @Query("SELECT DISTINCT s.userId FROM SkillScore s")
    List<UUID> findDistinctUserIds();
}