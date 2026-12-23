package com.example.jobservice.job.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "jobs")
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobLevel level;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobType type;

    @Column(nullable = false)
    private Integer quantity;

    @Column(length = 100)
    private String city;

    @Column(length = 500)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode", nullable = false, length = 20)
    private WorkMode workMode;

    @Column(name = "salary_min", precision = 15, scale = 0)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 15, scale = 0)
    private BigDecimal salaryMax;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "TEXT")
    private String requirements;

    @Column(columnDefinition = "TEXT")
    private String benefits;

    @Column(nullable = false)
    private LocalDate deadline;

    @Column(name = "preferred_batch", length = 100)
    private String preferredBatch;

    @Column(name = "duration_weeks")
    private Integer durationWeeks;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 20)
    private JobVisibility visibility = JobVisibility.PUBLIC;

    @Column(name = "assigned_mentor_id")
    private UUID assignedMentorId;

    @Column(name = "assigned_mentor_email", length = 200)
    private String assignedMentorEmail;

    @Column(name = "assigned_mentor_name", length = 200)
    private String assignedMentorName;

    @Column(name = "ioc_batch_id", length = 100)
    private String iocBatchId;

    @Column(name = "ioc_batch_name", length = 200)
    private String iocBatchName;

    @Column(name = "proposal_id")
    private UUID proposalId;

    @Column(name = "evaluation_template_id")
    private UUID evaluationTemplateId;

    @Column(name = "evaluation_template_name", length = 200)
    private String evaluationTemplateName;

    @Column(name = "ioc_sync_status", length = 30)
    private String iocSyncStatus;

    @Column(name = "ioc_sync_error", columnDefinition = "TEXT")
    private String iocSyncError;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobStatus status = JobStatus.DRAFT;

    @Column(name = "rejected_reason", length = 1000)
    private String rejectedReason;

    @Column(name = "reviewed_by", length = 100)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "owner_hr_id")
    private UUID ownerHrId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    public Job() {
    }

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (updatedAt == null) {
            updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (status == null) {
            status = JobStatus.DRAFT;
        }
        if (visibility == null) {
            visibility = JobVisibility.PUBLIC;
        }
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPosition() {
        return position;
    }

    public void setPosition(String position) {
        this.position = position;
    }

    public JobLevel getLevel() {
        return level;
    }

    public void setLevel(JobLevel level) {
        this.level = level;
    }

    public JobType getType() {
        return type;
    }

    public void setType(JobType type) {
        this.type = type;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public WorkMode getWorkMode() {
        return workMode;
    }

    public void setWorkMode(WorkMode workMode) {
        this.workMode = workMode;
    }

    public BigDecimal getSalaryMin() {
        return salaryMin;
    }

    public void setSalaryMin(BigDecimal salaryMin) {
        this.salaryMin = salaryMin;
    }

    public BigDecimal getSalaryMax() {
        return salaryMax;
    }

    public void setSalaryMax(BigDecimal salaryMax) {
        this.salaryMax = salaryMax;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getRequirements() {
        return requirements;
    }

    public void setRequirements(String requirements) {
        this.requirements = requirements;
    }

    public String getBenefits() {
        return benefits;
    }

    public void setBenefits(String benefits) {
        this.benefits = benefits;
    }

    public LocalDate getDeadline() {
        return deadline;
    }

    public void setDeadline(LocalDate deadline) {
        this.deadline = deadline;
    }

    public String getPreferredBatch() {
        return preferredBatch;
    }

    public void setPreferredBatch(String preferredBatch) {
        this.preferredBatch = preferredBatch;
    }

    public Integer getDurationWeeks() {
        return durationWeeks;
    }

    public void setDurationWeeks(Integer durationWeeks) {
        this.durationWeeks = durationWeeks;
    }

    public JobStatus getStatus() {
        return status;
    }

    public void setStatus(JobStatus status) {
        this.status = status;
    }

    public String getRejectedReason() {
        return rejectedReason;
    }

    public void setRejectedReason(String rejectedReason) {
        this.rejectedReason = rejectedReason;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(String reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public OffsetDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(OffsetDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public UUID getOwnerHrId() {
        return ownerHrId;
    }

    public void setOwnerHrId(UUID ownerHrId) {
        this.ownerHrId = ownerHrId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public JobVisibility getVisibility() {
        return visibility != null ? visibility : JobVisibility.PUBLIC;
    }

    public void setVisibility(JobVisibility visibility) {
        this.visibility = visibility != null ? visibility : JobVisibility.PUBLIC;
    }

    public UUID getAssignedMentorId() {
        return assignedMentorId;
    }

    public void setAssignedMentorId(UUID assignedMentorId) {
        this.assignedMentorId = assignedMentorId;
    }

    public String getAssignedMentorEmail() {
        return assignedMentorEmail;
    }

    public void setAssignedMentorEmail(String assignedMentorEmail) {
        this.assignedMentorEmail = assignedMentorEmail;
    }

    public String getAssignedMentorName() {
        return assignedMentorName;
    }

    public void setAssignedMentorName(String assignedMentorName) {
        this.assignedMentorName = assignedMentorName;
    }

    public String getIocBatchId() {
        return iocBatchId;
    }

    public void setIocBatchId(String iocBatchId) {
        this.iocBatchId = iocBatchId;
    }

    public String getIocBatchName() {
        return iocBatchName;
    }

    public void setIocBatchName(String iocBatchName) {
        this.iocBatchName = iocBatchName;
    }

    public UUID getProposalId() {
        return proposalId;
    }

    public void setProposalId(UUID proposalId) {
        this.proposalId = proposalId;
    }

    public UUID getEvaluationTemplateId() {
        return evaluationTemplateId;
    }

    public void setEvaluationTemplateId(UUID evaluationTemplateId) {
        this.evaluationTemplateId = evaluationTemplateId;
    }

    public String getEvaluationTemplateName() {
        return evaluationTemplateName;
    }

    public void setEvaluationTemplateName(String evaluationTemplateName) {
        this.evaluationTemplateName = evaluationTemplateName;
    }

    public String getIocSyncStatus() {
        return iocSyncStatus;
    }

    public void setIocSyncStatus(String iocSyncStatus) {
        this.iocSyncStatus = iocSyncStatus;
    }

    public String getIocSyncError() {
        return iocSyncError;
    }

    public void setIocSyncError(String iocSyncError) {
        this.iocSyncError = iocSyncError;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}

