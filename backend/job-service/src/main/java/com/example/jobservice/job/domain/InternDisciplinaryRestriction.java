package com.example.jobservice.job.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "intern_disciplinary_restrictions")
public class InternDisciplinaryRestriction {

    public static final String TYPE_BATCH_SUSPENDED = "BATCH_SUSPENDED";
    public static final String TYPE_GLOBAL_INTERNAL_REVOKED = "GLOBAL_INTERNAL_REVOKED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "source_complaint_id", nullable = false, unique = true)
    private UUID sourceComplaintId;

    @Column(name = "restriction_type", nullable = false, length = 40)
    private String restrictionType;

    @Column(name = "scope_batch_id", length = 64)
    private String scopeBatchId;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "lifted_by")
    private UUID liftedBy;

    @Column(name = "lifted_at")
    private OffsetDateTime liftedAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public UUID getSourceComplaintId() { return sourceComplaintId; }
    public void setSourceComplaintId(UUID sourceComplaintId) { this.sourceComplaintId = sourceComplaintId; }

    public String getRestrictionType() { return restrictionType; }
    public void setRestrictionType(String restrictionType) { this.restrictionType = restrictionType; }

    public String getScopeBatchId() { return scopeBatchId; }
    public void setScopeBatchId(String scopeBatchId) { this.scopeBatchId = scopeBatchId; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public UUID getLiftedBy() { return liftedBy; }
    public void setLiftedBy(UUID liftedBy) { this.liftedBy = liftedBy; }

    public OffsetDateTime getLiftedAt() { return liftedAt; }
    public void setLiftedAt(OffsetDateTime liftedAt) { this.liftedAt = liftedAt; }
}
