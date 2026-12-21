package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.EvidenceReport;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface EvidenceReportRepository extends JpaRepository<EvidenceReport, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM EvidenceReport r WHERE r.id = :id")
    Optional<EvidenceReport> findByIdForUpdate(@Param("id") UUID id);

    Page<EvidenceReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<EvidenceReport> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<EvidenceReport> findByStatusAndUserIdOrderByCreatedAtDesc(String status, UUID userId, Pageable pageable);

    Page<EvidenceReport> findByReporterIdOrUserIdOrderByCreatedAtDesc(UUID reporterId, UUID userId, Pageable pageable);

    Page<EvidenceReport> findByAssignedMentorIdOrderByCreatedAtDesc(UUID assignedMentorId, Pageable pageable);

    Page<EvidenceReport> findByAssignedMentorIdAndStatusOrderByCreatedAtDesc(UUID assignedMentorId, String status,
            Pageable pageable);

    Page<EvidenceReport> findAllByOrderByCreatedAtDesc(Pageable pageable);

    boolean existsByEvidenceIdAndUserIdAndStatusIn(UUID evidenceId, UUID userId, Collection<String> statuses);
}
