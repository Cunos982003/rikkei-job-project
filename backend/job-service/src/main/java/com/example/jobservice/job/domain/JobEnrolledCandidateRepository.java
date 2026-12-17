package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobEnrolledCandidateRepository extends JpaRepository<JobEnrolledCandidate, UUID> {

    List<JobEnrolledCandidate> findByJobIdAndStatusOrderByEnrolledAtAsc(UUID jobId, String status);

    List<JobEnrolledCandidate> findByJobId(UUID jobId);

    List<JobEnrolledCandidate> findByJobIdInAndStatus(Collection<UUID> jobIds, String status);

    List<JobEnrolledCandidate> findByUserIdAndStatus(UUID userId, String status);

    Optional<JobEnrolledCandidate> findByJobIdAndUserId(UUID jobId, UUID userId);

    boolean existsByJobIdAndUserIdAndStatus(UUID jobId, UUID userId, String status);

    long countByJobIdAndStatus(UUID jobId, String status);
}
