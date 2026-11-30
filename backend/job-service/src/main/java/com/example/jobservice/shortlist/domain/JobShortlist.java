package com.example.jobservice.shortlist.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "job_shortlists")
@IdClass(JobShortlistId.class)
public class JobShortlist {
    @Id @Column(name="job_id") private UUID jobId;
    @Id @Column(name="user_id") private UUID userId;
    @Column(name="created_at", nullable=false, updatable=false) private OffsetDateTime createdAt;

    public JobShortlist() {}
    public JobShortlist(UUID jobId, UUID userId) { this.jobId=jobId; this.userId=userId; }
    @PrePersist void prePersist(){ if(createdAt==null) createdAt=OffsetDateTime.now(ZoneOffset.UTC); }
    public UUID getJobId(){return jobId;} public UUID getUserId(){return userId;} public OffsetDateTime getCreatedAt(){return createdAt;}
}

