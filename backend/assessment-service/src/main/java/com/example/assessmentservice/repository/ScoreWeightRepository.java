package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.ScoreWeight;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO score_weights (id, source, weight, updated_at, updated_by)
            VALUES
                (:lmsId, 'LMS', 25.00, CURRENT_TIMESTAMP, :adminId),
                (:examId, 'EXAM', 25.00, CURRENT_TIMESTAMP, :adminId),
                (:internshipId, 'INTERNSHIP', 25.00, CURRENT_TIMESTAMP, :adminId),
                (:mentorId, 'MENTOR', 25.00, CURRENT_TIMESTAMP, :adminId)
            """, nativeQuery = true)
    int insertDefaultWeights(
            @Param("lmsId") UUID lmsId,
            @Param("examId") UUID examId,
            @Param("internshipId") UUID internshipId,
            @Param("mentorId") UUID mentorId,
            @Param("adminId") UUID adminId);
}