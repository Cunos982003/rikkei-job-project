package com.example.recruitment_service.repository;

import com.example.recruitment_service.entity.InternshipBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InternshipBatchRepository extends JpaRepository<InternshipBatch, UUID> {

    Optional<InternshipBatch> findByBatchCodeIgnoreCase(String batchCode);

    boolean existsByBatchCodeIgnoreCase(String batchCode);

    List<InternshipBatch> findAllByOrderByStartDateDescCreatedAtDesc();

    List<InternshipBatch> findByStatusNotOrderByStartDateDescCreatedAtDesc(InternshipBatch.Status excludedStatus);
}
