package com.example.jobservice.internalproposal.repository;

import com.example.jobservice.internalproposal.domain.InternalInternshipProposalCandidate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InternalInternshipProposalCandidateRepository
        extends JpaRepository<InternalInternshipProposalCandidate, UUID> {

    List<InternalInternshipProposalCandidate> findByProposalId(UUID proposalId);

    List<InternalInternshipProposalCandidate> findByProposalIdIn(Collection<UUID> proposalIds);
}
