package com.example.jobservice.job.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "complaint_execution_logs")
public class ComplaintExecutionLog {

    @Id
    @Column(name = "complaint_id", nullable = false)
    private UUID complaintId;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "action_type", nullable = false, length = 40)
    private String actionType;

    @Column(name = "violation_type", nullable = false, length = 64)
    private String violationType = "POLICY_VIOLATION";

    @Column(name = "violating_user_id", nullable = false)
    private UUID violatingUserId;

    @Column(name = "replacement_user_id")
    private UUID replacementUserId;

    @Column(name = "sync_status", nullable = false, length = 32)
    private String syncStatus;

    @Column(name = "sync_warnings", columnDefinition = "TEXT")
    private String syncWarnings;

    @Column(name = "executed_by")
    private UUID executedBy;

    @Column(name = "executed_at", nullable = false)
    private OffsetDateTime executedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @PrePersist
    protected void onCreate() {
        if (executedAt == null) executedAt = OffsetDateTime.now(ZoneOffset.UTC);
        if (violationType == null || violationType.isBlank()) violationType = "POLICY_VIOLATION";
    }

    public UUID getComplaintId() { return complaintId; }
    public void setComplaintId(UUID complaintId) { this.complaintId = complaintId; }

    public UUID getJobId() { return jobId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }

    public String getActionType() { return actionType; }
    public void setActionType(String actionType) { this.actionType = actionType; }

    public String getViolationType() { return violationType; }
    public void setViolationType(String violationType) { this.violationType = violationType; }

    public UUID getViolatingUserId() { return violatingUserId; }
    public void setViolatingUserId(UUID violatingUserId) { this.violatingUserId = violatingUserId; }

    public UUID getReplacementUserId() { return replacementUserId; }
    public void setReplacementUserId(UUID replacementUserId) { this.replacementUserId = replacementUserId; }

    public String getSyncStatus() { return syncStatus; }
    public void setSyncStatus(String syncStatus) { this.syncStatus = syncStatus; }

    public String getSyncWarnings() { return syncWarnings; }
    public void setSyncWarnings(String syncWarnings) { this.syncWarnings = syncWarnings; }

    public UUID getExecutedBy() { return executedBy; }
    public void setExecutedBy(UUID executedBy) { this.executedBy = executedBy; }

    public OffsetDateTime getExecutedAt() { return executedAt; }
    public void setExecutedAt(OffsetDateTime executedAt) { this.executedAt = executedAt; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
