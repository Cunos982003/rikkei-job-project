package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "score_adjustments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScoreAdjustment {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "skill_id", nullable = false, columnDefinition = "uuid")
    private UUID skillId;

    @Column(name = "old_score")
    private Short oldScore;

    @Column(name = "new_score", nullable = false)
    private Short newScore;

    @Column(nullable = false, columnDefinition = "text")
    private String reason;

    @Column(name = "admin_id", nullable = false, columnDefinition = "uuid")
    private UUID adminId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "removed_at")
    private OffsetDateTime removedAt;
}
