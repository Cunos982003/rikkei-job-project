package com.example.jobservice.internalproposal.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "internal_internship_proposals")
public class InternalInternshipProposal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "mentor_id", nullable = false)
    private UUID mentorId;

    @Column(name = "mentor_email", nullable = false, length = 200)
    private String mentorEmail;

    @Column(name = "mentor_name", length = 200)
    private String mentorName;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "target_hr_id")
    private UUID targetHrId;

    @Column(name = "target_hr_email", length = 200)
    private String targetHrEmail;

    @Column(name = "target_hr_name", length = 200)
    private String targetHrName;

    @Column(name = "created_by_role", nullable = false, length = 20)
    private String createdByRole = "MENTOR";

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Column(name = "created_by_name", length = 200)
    private String createdByName;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, length = 255)
    private String position;

    @Column(name = "ioc_batch_id", nullable = false, length = 100)
    private String iocBatchId;

    @Column(name = "ioc_batch_name", length = 200)
    private String iocBatchName;

    @Column(name = "group_name", length = 200)
    private String groupName;

    @Column(name = "topic_name", length = 300)
    private String topicName;

    @Column(name = "duration_weeks")
    private Integer durationWeeks;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Column(name = "hr_note", columnDefinition = "TEXT")
    private String hrNote;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProposalStatus status = ProposalStatus.PENDING;

    @Column(name = "created_job_id")
    private UUID createdJobId;

    @Column(name = "hr_modified", nullable = false)
    private boolean hrModified = false;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @PrePersist
    public void prePersist() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null) status = ProposalStatus.PENDING;
        if (createdByRole == null || createdByRole.isBlank()) createdByRole = "MENTOR";
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getMentorId() { return mentorId; }
    public void setMentorId(UUID mentorId) { this.mentorId = mentorId; }

    public String getMentorEmail() { return mentorEmail; }
    public void setMentorEmail(String mentorEmail) { this.mentorEmail = mentorEmail; }

    public String getMentorName() { return mentorName; }
    public void setMentorName(String mentorName) { this.mentorName = mentorName; }

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }

    public UUID getTargetHrId() { return targetHrId; }
    public void setTargetHrId(UUID targetHrId) { this.targetHrId = targetHrId; }

    public String getTargetHrEmail() { return targetHrEmail; }
    public void setTargetHrEmail(String targetHrEmail) { this.targetHrEmail = targetHrEmail; }

    public String getTargetHrName() { return targetHrName; }
    public void setTargetHrName(String targetHrName) { this.targetHrName = targetHrName; }

    public String getCreatedByRole() { return createdByRole; }
    public void setCreatedByRole(String createdByRole) { this.createdByRole = createdByRole; }

    public UUID getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(UUID createdByUserId) { this.createdByUserId = createdByUserId; }

    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }

    public String getIocBatchId() { return iocBatchId; }
    public void setIocBatchId(String iocBatchId) { this.iocBatchId = iocBatchId; }

    public String getIocBatchName() { return iocBatchName; }
    public void setIocBatchName(String iocBatchName) { this.iocBatchName = iocBatchName; }

    public String getGroupName() { return groupName; }
    public void setGroupName(String groupName) { this.groupName = groupName; }

    public String getTopicName() { return topicName; }
    public void setTopicName(String topicName) { this.topicName = topicName; }

    public Integer getDurationWeeks() { return durationWeeks; }
    public void setDurationWeeks(Integer durationWeeks) { this.durationWeeks = durationWeeks; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public String getHrNote() { return hrNote; }
    public void setHrNote(String hrNote) { this.hrNote = hrNote; }

    public ProposalStatus getStatus() { return status; }
    public void setStatus(ProposalStatus status) { this.status = status; }

    public UUID getCreatedJobId() { return createdJobId; }
    public void setCreatedJobId(UUID createdJobId) { this.createdJobId = createdJobId; }

    public boolean isHrModified() { return hrModified; }
    public void setHrModified(boolean hrModified) { this.hrModified = hrModified; }

    public UUID getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(UUID reviewedBy) { this.reviewedBy = reviewedBy; }

    public OffsetDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(OffsetDateTime reviewedAt) { this.reviewedAt = reviewedAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
