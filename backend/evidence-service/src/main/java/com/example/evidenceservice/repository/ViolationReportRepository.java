package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.ViolationReport;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ViolationReportRepository extends JpaRepository<ViolationReport, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ViolationReport r WHERE r.id = :id")
    Optional<ViolationReport> findByIdForUpdate(@Param("id") UUID id);

    boolean existsByTargetTypeAndTargetIdAndReporterIdAndStatus(
            String targetType, UUID targetId, UUID reporterId, String status);

    Page<ViolationReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
    Page<ViolationReport> findByTargetTypeOrderByCreatedAtDesc(String targetType, Pageable pageable);
    Page<ViolationReport> findByStatusAndTargetTypeOrderByCreatedAtDesc(String status, String targetType, Pageable pageable);
    Page<ViolationReport> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
