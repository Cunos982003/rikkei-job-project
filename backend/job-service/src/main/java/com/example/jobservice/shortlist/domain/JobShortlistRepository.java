package com.example.jobservice.shortlist.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface JobShortlistRepository extends JpaRepository<JobShortlist, JobShortlistId> {
    long countByJobId(UUID jobId);

    @Query("SELECT s.jobId, COUNT(s) FROM JobShortlist s WHERE s.jobId IN :jobIds GROUP BY s.jobId")
    List<Object[]> countByJobIdIn(@Param("jobIds") Collection<UUID> jobIds);

    boolean existsByJobIdAndUserId(UUID jobId, UUID userId);
    List<JobShortlist> findByJobId(UUID jobId);
    void deleteByJobIdAndUserId(UUID jobId, UUID userId);
}
