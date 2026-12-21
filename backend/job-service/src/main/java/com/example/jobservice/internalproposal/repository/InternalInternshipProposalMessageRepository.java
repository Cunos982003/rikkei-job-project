package com.example.jobservice.internalproposal.repository;

import com.example.jobservice.internalproposal.domain.InternalInternshipProposalMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InternalInternshipProposalMessageRepository
        extends JpaRepository<InternalInternshipProposalMessage, UUID> {

    List<InternalInternshipProposalMessage> findByProposalIdOrderByCreatedAtAsc(UUID proposalId);

    List<InternalInternshipProposalMessage> findByProposalIdInOrderByCreatedAtAsc(Collection<UUID> proposalIds);
}
