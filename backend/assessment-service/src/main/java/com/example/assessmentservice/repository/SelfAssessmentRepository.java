package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.SelfAssessment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SelfAssessmentRepository extends JpaRepository<SelfAssessment, UUID> {

    Optional<SelfAssessment> findTopByUserIdOrderBySubmittedAtDesc(UUID userId);
}
