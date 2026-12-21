package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "evaluations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Evaluation {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_SUBMITTED = "SUBMITTED";
    public static final String CONTEXT_INTERNSHIP = "INTERNSHIP";
    public static final String CONTEXT_INTERVIEW = "INTERVIEW";
    public static final String MODE_TEMPLATE = "TEMPLATE";
    public static final String MODE_JD_SKILL = "JD_SKILL";

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Version
    @Builder.Default
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "template_id", nullable = true)
    private EvaluationTemplate template;

    @Builder.Default
    @Column(name = "evaluation_mode", nullable = false, length = 20)
    private String evaluationMode = MODE_TEMPLATE;

    @Column(name = "job_id", columnDefinition = "uuid")
    private UUID jobId;

    @Column(name = "job_title_snapshot", length = 255)
    private String jobTitleSnapshot;

    @Column(name = "company_name_snapshot", length = 255)
    private String companyNameSnapshot;

    @Column(name = "job_visibility_snapshot", length = 20)
    private String jobVisibilitySnapshot;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "mentor_id", nullable = false, columnDefinition = "uuid")
    private UUID mentorId;

    @Column(nullable = false, length = 20)
    private String context;

    @Column(name = "batch_id", length = 100)
    private String batchId;

    @Column(name = "period_label", length = 120)
    private String periodLabel;

    @Column(name = "interview_round_id", columnDefinition = "uuid")
    private UUID interviewRoundId;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = STATUS_DRAFT;

    @Column(name = "overall_comment", columnDefinition = "text")
    private String overallComment;

    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "evaluation", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<EvaluationScore> scores = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null)
            this.createdAt = now;
        if (this.updatedAt == null)
            this.updatedAt = now;
        if (this.status == null)
            this.status = STATUS_DRAFT;
        if (this.evaluationMode == null || this.evaluationMode.isBlank())
            this.evaluationMode = MODE_TEMPLATE;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}
