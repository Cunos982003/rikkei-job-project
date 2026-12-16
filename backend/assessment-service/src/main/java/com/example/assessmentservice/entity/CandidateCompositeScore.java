package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "candidate_composite_scores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CandidateCompositeScore {

    @Id
    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "overall_score", nullable = false)
    private Short overallScore;

    @Column(nullable = false, length = 20)
    private String level;

    @Column(name = "verified_skill_count", nullable = false)
    private int verifiedSkillCount;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
