package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.ProfileBadge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfileBadgeRepository extends JpaRepository<ProfileBadge, UUID> {
    List<ProfileBadge> findByUserId(UUID userId);
    List<ProfileBadge> findByUserIdOrderByGrantedAtDesc(UUID userId);
    List<ProfileBadge> findByUserIdAndRevokedAtIsNull(UUID userId);
    Optional<ProfileBadge> findByUserIdAndBadgeRuleIdAndRevokedAtIsNull(UUID userId, UUID badgeRuleId);
}
