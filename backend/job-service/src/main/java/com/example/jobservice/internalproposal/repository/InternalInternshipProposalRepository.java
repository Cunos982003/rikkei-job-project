package com.example.jobservice.internalproposal.repository;

import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InternalInternshipProposalRepository extends JpaRepository<InternalInternshipProposal, UUID> {

    List<InternalInternshipProposal> findByMentorIdOrderByCreatedAtDesc(UUID mentorId);

    List<InternalInternshipProposal> findByMentorIdAndStatusOrderByCreatedAtDesc(UUID mentorId, ProposalStatus status);

    List<InternalInternshipProposal> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    List<InternalInternshipProposal> findByCompanyIdAndStatusOrderByCreatedAtDesc(UUID companyId, ProposalStatus status);

    List<InternalInternshipProposal> findByCreatedByRoleOrderByCreatedAtDesc(String createdByRole);

    List<InternalInternshipProposal> findByCreatedByRoleAndStatusOrderByCreatedAtDesc(String createdByRole, ProposalStatus status);

    List<InternalInternshipProposal> findAllByOrderByCreatedAtDesc();

    List<InternalInternshipProposal> findByStatusOrderByCreatedAtDesc(ProposalStatus status);

    Optional<InternalInternshipProposal> findFirstByCreatedJobIdOrderByCreatedAtDesc(UUID createdJobId);
}
