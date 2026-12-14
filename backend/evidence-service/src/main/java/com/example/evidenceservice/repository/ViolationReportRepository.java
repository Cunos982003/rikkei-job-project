package com.example.evidenceservice.repository;

import com.example.evidenceservice.entity.ViolationReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ViolationReportRepository extends JpaRepository<ViolationReport, UUID> {
    Page<ViolationReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
    Page<ViolationReport> findByTargetTypeOrderByCreatedAtDesc(String targetType, Pageable pageable);
    Page<ViolationReport> findByStatusAndTargetTypeOrderByCreatedAtDesc(String status, String targetType, Pageable pageable);
    Page<ViolationReport> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
