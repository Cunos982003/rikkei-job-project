package com.example.evidenceservice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "evidence_reports")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvidenceReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @Column(name = "evidence_id", nullable = false, columnDefinition = "uuid")
    private UUID evidenceId;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "reporter_id", columnDefinition = "uuid")
    private UUID reporterId;

    @Column(name = "target_type", nullable = false, length = 30)
    @Builder.Default
    private String targetType = "SKILL_EVIDENCE";

    @Column(name = "target_label", length = 255)
    private String targetLabel;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "OPEN";

    @Column(name = "resolution_note", columnDefinition = "TEXT")
    private String resolutionNote;

    @Column(name = "handled_by", columnDefinition = "uuid")
    private UUID handledBy;

    @Column(name = "assigned_mentor_id", columnDefinition = "uuid")
    private UUID assignedMentorId;

    @Column(name = "assigned_mentor_email", length = 200)
    private String assignedMentorEmail;

    @Column(name = "forwarded_by", columnDefinition = "uuid")
    private UUID forwardedBy;

    @Column(name = "forwarded_at")
    private OffsetDateTime forwardedAt;

    @Column(name = "admin_note", columnDefinition = "TEXT")
    private String adminNote;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;
}
