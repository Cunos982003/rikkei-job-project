package com.example.profileservice.repository;

import com.example.profileservice.entity.ScoreWeight;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScoreWeightRepository extends JpaRepository<ScoreWeight, UUID> {
    Optional<ScoreWeight> findBySource(String source);
    List<ScoreWeight> findAllByOrderBySourceAsc();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query(value = "UPDATE score_weights SET weight = CASE source WHEN 'LMS' THEN :lms WHEN 'EXAM' THEN :exam WHEN 'INTERNSHIP' THEN :internship WHEN 'MENTOR' THEN :mentor END, updated_at = CURRENT_TIMESTAMP, updated_by = :adminId WHERE source IN ('LMS','EXAM','INTERNSHIP','MENTOR')", nativeQuery = true)
    int updateAllWeights(BigDecimal lms, BigDecimal exam, BigDecimal internship, BigDecimal mentor, UUID adminId);
}