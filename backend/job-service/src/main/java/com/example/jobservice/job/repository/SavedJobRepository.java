package com.example.jobservice.job.repository;

import com.example.jobservice.job.domain.SavedJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedJobRepository extends JpaRepository<SavedJob, UUID> {

    List<SavedJob> findByUserIdOrderBySavedAtDesc(UUID userId);

    Optional<SavedJob> findByUserIdAndJobId(UUID userId, UUID jobId);
}
