package com.example.profileservice.repository;

import com.example.profileservice.entity.BadgeRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BadgeRuleRepository extends JpaRepository<BadgeRule, UUID> {
    Optional<BadgeRule> findByCode(String code);
    List<BadgeRule> findAllByOrderByCodeAsc();
}
