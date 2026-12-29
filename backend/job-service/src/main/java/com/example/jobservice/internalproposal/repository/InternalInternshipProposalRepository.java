package com.example.jobservice.internalproposal.repository;

import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InternalInternshipProposalRepository extends JpaRepository<InternalInternshipProposal, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM InternalInternshipProposal p WHERE p.id = :id")
    Optional<InternalInternshipProposal> findByIdForUpdate(@Param("id") UUID id);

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
