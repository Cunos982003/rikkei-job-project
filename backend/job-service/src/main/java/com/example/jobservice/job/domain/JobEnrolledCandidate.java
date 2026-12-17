package com.example.jobservice.job.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
        name = "job_enrolled_candidates",
        uniqueConstraints = @UniqueConstraint(name = "uq_job_enrolled_candidates", columnNames = {"job_id", "user_id"})
)
public class JobEnrolledCandidate {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_REMOVED = "REMOVED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "candidate_email", length = 200)
    private String candidateEmail;

    @Column(name = "candidate_name", length = 200)
    private String candidateName;

    @Column(name = "batch_id", length = 100)
    private String batchId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = STATUS_ACTIVE;

    @Column(name = "enrolled_by")
    private UUID enrolledBy;

    @Column(name = "enrolled_at", nullable = false)
    private OffsetDateTime enrolledAt;

    @Column(name = "removed_at")
    private OffsetDateTime removedAt;

    @Column(name = "removal_reason", columnDefinition = "TEXT")
    private String removalReason;

    @Column(name = "source_complaint_id")
    private UUID sourceComplaintId;

    @PrePersist
    public void prePersist() {
        if (enrolledAt == null) {
            enrolledAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (status == null || status.isBlank()) {
            status = STATUS_ACTIVE;
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getJobId() { return jobId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getCandidateEmail() { return candidateEmail; }
    public void setCandidateEmail(String candidateEmail) { this.candidateEmail = candidateEmail; }

    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }

    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public UUID getEnrolledBy() { return enrolledBy; }
    public void setEnrolledBy(UUID enrolledBy) { this.enrolledBy = enrolledBy; }

    public OffsetDateTime getEnrolledAt() { return enrolledAt; }
    public void setEnrolledAt(OffsetDateTime enrolledAt) { this.enrolledAt = enrolledAt; }

    public OffsetDateTime getRemovedAt() { return removedAt; }
    public void setRemovedAt(OffsetDateTime removedAt) { this.removedAt = removedAt; }

    public String getRemovalReason() { return removalReason; }
    public void setRemovalReason(String removalReason) { this.removalReason = removalReason; }

    public UUID getSourceComplaintId() { return sourceComplaintId; }
    public void setSourceComplaintId(UUID sourceComplaintId) { this.sourceComplaintId = sourceComplaintId; }
}
