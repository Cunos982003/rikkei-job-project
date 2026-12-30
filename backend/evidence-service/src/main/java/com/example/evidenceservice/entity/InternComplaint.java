package com.example.evidenceservice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "intern_complaints")
@Getter
@Setter
@NoArgsConstructor
public class InternComplaint {

    public static final String STATUS_PENDING_STAFF_REVIEW = "PENDING_STAFF_REVIEW";
    public static final String STATUS_REJECTED_BY_STAFF = "REJECTED_BY_STAFF";
    public static final String STATUS_ASSIGNED_TO_MENTOR = "ASSIGNED_TO_MENTOR";
    public static final String STATUS_PENDING_STAFF_APPROVAL = "PENDING_STAFF_APPROVAL";
    public static final String STATUS_EXECUTING = "EXECUTING";
    public static final String STATUS_REVISION_REQUIRED = "REVISION_REQUIRED";
    public static final String STATUS_EXECUTION_FAILED = "EXECUTION_FAILED";
    public static final String STATUS_COMPENSATION_PENDING = "COMPENSATION_PENDING";
    public static final String STATUS_EXECUTED = "EXECUTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public static final String VIOLATION_POLICY = "POLICY_VIOLATION";
    public static final String VIOLATION_SERIOUS = "SERIOUS_VIOLATION";
    public static final String VIOLATION_ETHICS = "ETHICS_VIOLATION";

    public static final String ACTION_REMOVE_ONLY = "REMOVE_ONLY";
    public static final String ACTION_REMOVE_AND_REPLACE = "REMOVE_AND_REPLACE";
    public static final String ACTION_KEEP_INTERN = "KEEP_INTERN";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "job_title", nullable = false, length = 255)
    private String jobTitle;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "company_name", nullable = false, length = 255)
    private String companyName;

    @Column(name = "ioc_batch_id", nullable = false, length = 64)
    private String iocBatchId;

    @Column(name = "ioc_batch_name", length = 255)
    private String iocBatchName;

    @Column(name = "hr_user_id", nullable = false)
    private UUID hrUserId;

    @Column(name = "hr_name", length = 255)
    private String hrName;

    @Column(name = "violating_user_id", nullable = false)
    private UUID violatingUserId;

    @Column(name = "violating_user_name", length = 255)
    private String violatingUserName;

    @Column(name = "violating_user_email", length = 255)
    private String violatingUserEmail;

    @Column(name = "mentor_id", nullable = false)
    private UUID mentorId;

    @Column(name = "mentor_name", length = 255)
    private String mentorName;

    @Column(name = "mentor_email", length = 255)
    private String mentorEmail;

    @Column(name = "violation_type", nullable = false, length = 64)
    private String violationType;

    @Column(name = "confirmed_violation_type", length = 64)
    private String confirmedViolationType;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "evidence_note", columnDefinition = "TEXT")
    private String evidenceNote;

    @Column(name = "status", nullable = false, length = 40)
    private String status = STATUS_PENDING_STAFF_REVIEW;

    @Column(name = "revision_round", nullable = false)
    private int revisionRound = 0;

    @Column(name = "staff_reviewer_id")
    private UUID staffReviewerId;

    @Column(name = "staff_review_note", columnDefinition = "TEXT")
    private String staffReviewNote;

    @Column(name = "staff_reviewed_at")
    private OffsetDateTime staffReviewedAt;

    @Column(name = "proposed_action", length = 40)
    private String proposedAction;

    @Column(name = "mentor_resolution_note", columnDefinition = "TEXT")
    private String mentorResolutionNote;

    @Column(name = "replacement_user_id")
    private UUID replacementUserId;

    @Column(name = "replacement_user_name", length = 255)
    private String replacementUserName;

    @Column(name = "replacement_user_email", length = 255)
    private String replacementUserEmail;

    @Column(name = "mentor_responded_at")
    private OffsetDateTime mentorRespondedAt;

    @Column(name = "staff_approver_id")
    private UUID staffApproverId;

    @Column(name = "staff_rejection_reason", columnDefinition = "TEXT")
    private String staffRejectionReason;

    @Column(name = "staff_suggestion", columnDefinition = "TEXT")
    private String staffSuggestion;

    @Column(name = "staff_approval_note", columnDefinition = "TEXT")
    private String staffApprovalNote;

    @Column(name = "executed_at")
    private OffsetDateTime executedAt;

    @Column(name = "execution_error", columnDefinition = "TEXT")
    private String executionError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null || status.isBlank()) status = STATUS_PENDING_STAFF_REVIEW;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public String getEffectiveViolationType() {
        return confirmedViolationType != null && !confirmedViolationType.isBlank()
                ? confirmedViolationType
                : violationType;
    }
}
