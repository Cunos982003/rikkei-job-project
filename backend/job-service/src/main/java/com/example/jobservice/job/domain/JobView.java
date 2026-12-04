package com.example.jobservice.job.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "job_views")
public class JobView {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "viewed_at", nullable = false)
    private OffsetDateTime viewedAt;

    public JobView() {
    }

    public JobView(UUID jobId, UUID userId) {
        this.jobId = jobId;
        this.userId = userId;
        this.viewedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    @PrePersist
    public void prePersist() {
        if (viewedAt == null) {
            viewedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getJobId() {
        return jobId;
    }

    public void setJobId(UUID jobId) {
        this.jobId = jobId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public OffsetDateTime getViewedAt() {
        return viewedAt;
    }

    public void setViewedAt(OffsetDateTime viewedAt) {
        this.viewedAt = viewedAt;
    }
}

