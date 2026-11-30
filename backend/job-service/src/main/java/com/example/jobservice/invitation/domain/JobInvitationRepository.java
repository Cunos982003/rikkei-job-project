package com.example.jobservice.invitation.domain;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface JobInvitationRepository extends JpaRepository<JobInvitation,UUID>{
 long countByJobId(UUID jobId);
 boolean existsByJobIdAndCandidateUserId(UUID jobId,UUID candidateUserId);
 Optional<JobInvitation> findByJobIdAndCandidateUserId(UUID jobId,UUID candidateUserId);
 Optional<JobInvitation> findByIdAndCandidateUserId(UUID id,UUID candidateUserId);
 List<JobInvitation> findByJobId(UUID jobId);
 List<JobInvitation> findByCandidateUserId(UUID candidateUserId);
}

