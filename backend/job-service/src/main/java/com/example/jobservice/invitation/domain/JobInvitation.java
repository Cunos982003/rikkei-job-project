package com.example.jobservice.invitation.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime; import java.time.ZoneOffset; import java.util.UUID;

@Entity @Table(name="job_invitations")
public class JobInvitation {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="job_id",nullable=false) private UUID jobId;
    @Column(name="company_id",nullable=false) private UUID companyId;
    @Column(name="candidate_user_id",nullable=false) private UUID candidateUserId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private InvitationStatus status=InvitationStatus.PENDING;
    @Column(columnDefinition="TEXT") private String message;
    @Column(name="created_at",nullable=false,updatable=false) private OffsetDateTime createdAt;
    @Column(name="updated_at",nullable=false) private OffsetDateTime updatedAt;
    public JobInvitation(){}
    public JobInvitation(UUID jobId,UUID companyId,UUID candidateUserId,String message){this.jobId=jobId;this.companyId=companyId;this.candidateUserId=candidateUserId;this.message=message;}
    @PrePersist void pre(){if(createdAt==null)createdAt=OffsetDateTime.now(ZoneOffset.UTC);if(updatedAt==null)updatedAt=createdAt;if(status==null)status=InvitationStatus.PENDING;}
    @PreUpdate void upd(){updatedAt=OffsetDateTime.now(ZoneOffset.UTC);}
    public UUID getId(){return id;} public UUID getJobId(){return jobId;} public UUID getCompanyId(){return companyId;} public UUID getCandidateUserId(){return candidateUserId;} public InvitationStatus getStatus(){return status;} public void setStatus(InvitationStatus status){this.status=status;} public String getMessage(){return message;} public OffsetDateTime getCreatedAt(){return createdAt;} public OffsetDateTime getUpdatedAt(){return updatedAt;}
}

