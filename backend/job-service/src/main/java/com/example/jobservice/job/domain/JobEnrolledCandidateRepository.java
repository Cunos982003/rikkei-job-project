package com.example.jobservice.job.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobEnrolledCandidateRepository extends JpaRepository<JobEnrolledCandidate, UUID> {

    List<JobEnrolledCandidate> findByJobIdAndStatusOrderByEnrolledAtAsc(UUID jobId, String status);

    List<JobEnrolledCandidate> findByJobIdOrderByEnrolledAtAsc(UUID jobId);

    List<JobEnrolledCandidate> findByJobId(UUID jobId);

    List<JobEnrolledCandidate> findByJobIdInOrderByEnrolledAtAsc(Collection<UUID> jobIds);

    List<JobEnrolledCandidate> findByJobIdInAndStatus(Collection<UUID> jobIds, String status);

    List<JobEnrolledCandidate> findByJobIdInAndStatusIn(Collection<UUID> jobIds, Collection<String> statuses);

    List<JobEnrolledCandidate> findByJobIdAndStatusInOrderByEnrolledAtAsc(UUID jobId, Collection<String> statuses);

    List<JobEnrolledCandidate> findByUserIdAndStatus(UUID userId, String status);

    List<JobEnrolledCandidate> findByUserIdAndStatusIn(UUID userId, Collection<String> statuses);

    List<JobEnrolledCandidate> findByUserIdInAndStatus(Collection<UUID> userIds, String status);

    List<JobEnrolledCandidate> findByBatchIdAndStatus(String batchId, String status);

    boolean existsByUserIdAndBatchIdAndStatusAndJobIdNot(UUID userId, String batchId, String status, UUID jobId);

    boolean existsByUserIdAndBatchIdAndStatus(UUID userId, String batchId, String status);

    Optional<JobEnrolledCandidate> findByJobIdAndUserId(UUID jobId, UUID userId);

    boolean existsByJobIdAndUserIdAndStatus(UUID jobId, UUID userId, String status);

    long countByJobIdAndStatus(UUID jobId, String status);

    @Query("SELECT e.jobId, COUNT(e) FROM JobEnrolledCandidate e WHERE e.jobId IN :jobIds AND e.status = :status GROUP BY e.jobId")
    List<Object[]> countByJobIdInAndStatus(@Param("jobIds") Collection<UUID> jobIds, @Param("status") String status);
}
