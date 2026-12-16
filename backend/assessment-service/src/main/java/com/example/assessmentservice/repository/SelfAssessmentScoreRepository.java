package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.SelfAssessmentScore;
import com.example.assessmentservice.entity.SelfAssessmentScoreId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SelfAssessmentScoreRepository extends JpaRepository<SelfAssessmentScore, SelfAssessmentScoreId> {

    @Query("SELECT sc FROM SelfAssessmentScore sc JOIN FETCH sc.skill WHERE sc.assessment.id = :assessmentId")
    List<SelfAssessmentScore> findWithSkillByAssessmentId(@Param("assessmentId") UUID assessmentId);
}
