package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.Evaluation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Evaluation e WHERE e.id = :id")
    Optional<Evaluation> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT DISTINCT e FROM Evaluation e
            LEFT JOIN FETCH e.template t
            LEFT JOIN FETCH e.scores s
            LEFT JOIN FETCH s.criterion c
            LEFT JOIN FETCH c.skill
            WHERE e.id = :id
            """)
    Optional<Evaluation> findDetailedById(@Param("id") UUID id);

    @Query("""
            SELECT DISTINCT e FROM Evaluation e
            LEFT JOIN FETCH e.template t
            LEFT JOIN FETCH e.scores s
            LEFT JOIN FETCH s.criterion c
            LEFT JOIN FETCH c.skill
            WHERE e.userId = :userId AND e.status = :status
            ORDER BY e.submittedAt DESC, e.createdAt DESC
            """)
    List<Evaluation> findDetailedByUserIdAndStatus(
            @Param("userId") UUID userId,
            @Param("status") String status);

    List<Evaluation> findByMentorIdOrderByCreatedAtDesc(UUID mentorId);

    @Query("""
            SELECT DISTINCT e FROM Evaluation e
            LEFT JOIN FETCH e.template t
            LEFT JOIN FETCH e.scores s
            LEFT JOIN FETCH s.criterion c
            LEFT JOIN FETCH c.skill
            WHERE e.mentorId = :mentorId
            ORDER BY e.updatedAt DESC, e.createdAt DESC
            """)
    List<Evaluation> findDetailedByMentorId(@Param("mentorId") UUID mentorId);

    Optional<Evaluation> findFirstByMentorIdAndUserIdAndContextAndBatchIdOrderByUpdatedAtDesc(
            UUID mentorId, UUID userId, String context, String batchId);

    Optional<Evaluation> findFirstByMentorIdAndUserIdAndJobIdAndBatchIdOrderByUpdatedAtDesc(
            UUID mentorId, UUID userId, UUID jobId, String batchId);

    Optional<Evaluation> findFirstByMentorIdAndUserIdAndJobIdOrderByUpdatedAtDesc(
            UUID mentorId, UUID userId, UUID jobId);

    Optional<Evaluation> findFirstByMentorIdAndInterviewRoundIdOrderByUpdatedAtDesc(
            UUID mentorId, UUID interviewRoundId);

    boolean existsByTemplateId(UUID templateId);
}
