package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.EvidenceReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EvidenceReportRepository extends JpaRepository<EvidenceReport, UUID> {
    Page<EvidenceReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
    Page<EvidenceReport> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
    Page<EvidenceReport> findByStatusAndUserIdOrderByCreatedAtDesc(String status, UUID userId, Pageable pageable);
    Page<EvidenceReport> findByReporterIdOrUserIdOrderByCreatedAtDesc(UUID reporterId, UUID userId, Pageable pageable);
    Page<EvidenceReport> findAllByOrderByCreatedAtDesc(Pageable pageable);
    boolean existsByEvidenceIdAndUserIdAndStatus(UUID evidenceId, UUID userId, String status);
}
