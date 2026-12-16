package com.example.assessmentservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SelfAssessmentScoreId implements Serializable {

    @Column(name = "assessment_id", columnDefinition = "uuid")
    private UUID assessmentId;

    @Column(name = "skill_id", columnDefinition = "uuid")
    private UUID skillId;
}
