package com.example.jobservice.internalproposal.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(
        name = "internal_internship_proposal_candidates",
        uniqueConstraints = @UniqueConstraint(name = "uq_proposal_candidate", columnNames = {"proposal_id", "user_id"})
)
public class InternalInternshipProposalCandidate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "proposal_id", nullable = false)
    private UUID proposalId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "candidate_email", length = 200)
    private String candidateEmail;

    @Column(name = "candidate_name", length = 200)
    private String candidateName;

    @Column(length = 500)
    private String note;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getProposalId() { return proposalId; }
    public void setProposalId(UUID proposalId) { this.proposalId = proposalId; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getCandidateEmail() { return candidateEmail; }
    public void setCandidateEmail(String candidateEmail) { this.candidateEmail = candidateEmail; }

    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
