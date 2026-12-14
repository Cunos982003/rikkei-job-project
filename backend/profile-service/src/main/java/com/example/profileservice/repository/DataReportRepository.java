package com.example.profileservice.repository;

import com.example.profileservice.dto.DataReportAdminResponse;
import com.example.profileservice.entity.DataReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DataReportRepository extends JpaRepository<DataReport, UUID> {
    Page<DataReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<DataReport> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"evidence", "evidence.skill"})
    @Query("SELECT d FROM DataReport d WHERE (:status IS NULL OR d.status = :status) " +
           "ORDER BY d.createdAt DESC")
    Page<DataReport> findWithStatusFilter(@Param("status") String status, Pageable pageable);

    @Query("SELECT new com.example.profileservice.dto.DataReportAdminResponse(" +
           "d.id, d.userId, p.fullName, p.email, e.id, e.title, e.source, " +
           "s.code, s.name, s.group, " +
           "d.content, d.status, d.resolution, d.resolvedBy, d.resolvedAt, d.createdAt) " +
           "FROM DataReport d JOIN d.evidence e JOIN e.skill s " +
           "LEFT JOIN CandidateProfile p ON p.userId = d.userId " +
           "WHERE (:status IS NULL OR d.status = :status) " +
           "ORDER BY d.createdAt DESC")
    Page<DataReportAdminResponse> findWithStatusFilterDto(@Param("status") String status, Pageable pageable);

    List<DataReport> findByEvidenceId(UUID evidenceId);

    Optional<DataReport> findByEvidenceIdAndUserIdAndStatus(UUID evidenceId, UUID userId, String status);

    List<DataReport> findByUserIdOrderByCreatedAtDesc(UUID userId);

    @EntityGraph(attributePaths = {"evidence", "evidence.skill"})
    @Query("SELECT d FROM DataReport d WHERE d.id = :id")
    Optional<DataReport> findByIdWithEvidence(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"evidence", "evidence.skill"})
    @Query("SELECT d FROM DataReport d WHERE d.userId = :userId ORDER BY d.createdAt DESC")
    List<DataReport> findByUserIdWithEvidence(@Param("userId") UUID userId);
}