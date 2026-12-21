package com.example.jobservice.invitation.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.*;

public interface JobInvitationRepository extends JpaRepository<JobInvitation, UUID> {
    long countByJobId(UUID jobId);

    @Query("SELECT i.jobId, COUNT(i) FROM JobInvitation i WHERE i.jobId IN :jobIds GROUP BY i.jobId")
    List<Object[]> countByJobIdIn(@Param("jobIds") Collection<UUID> jobIds);

    boolean existsByJobIdAndCandidateUserId(UUID jobId, UUID candidateUserId);
    Optional<JobInvitation> findByJobIdAndCandidateUserId(UUID jobId, UUID candidateUserId);
    Optional<JobInvitation> findByIdAndCandidateUserId(UUID id, UUID candidateUserId);
    List<JobInvitation> findByJobId(UUID jobId);
    List<JobInvitation> findByCandidateUserId(UUID candidateUserId);
}
