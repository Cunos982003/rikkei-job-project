package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "self_assessment_scores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SelfAssessmentScore {

    @EmbeddedId
    private SelfAssessmentScoreId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("assessmentId")
    @JoinColumn(name = "assessment_id", nullable = false)
    private SelfAssessment assessment;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("skillId")
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @Column(nullable = false)
    private Short score;

    @Column(columnDefinition = "text")
    private String note;
}
