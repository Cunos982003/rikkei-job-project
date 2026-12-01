package com.example.jobservice.shortlist.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.UUID;

public interface JobShortlistRepository extends JpaRepository<JobShortlist, JobShortlistId> {
    long countByJobId(UUID jobId);
    boolean existsByJobIdAndUserId(UUID jobId, UUID userId);
    List<JobShortlist> findByJobId(UUID jobId);
    void deleteByJobIdAndUserId(UUID jobId, UUID userId);
}

