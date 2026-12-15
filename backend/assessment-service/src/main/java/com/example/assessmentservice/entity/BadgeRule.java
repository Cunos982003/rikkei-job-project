package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "badge_rules")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BadgeRule {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 150)
    private String name;

    @Column(length = 50)
    private String icon;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "skill_id", columnDefinition = "uuid")
    private UUID skillId;

    @Column(name = "min_score", precision = 5, scale = 2)
    private BigDecimal minScore;

    @Column(name = "need_internship_task", nullable = false)
    @Builder.Default
    private boolean needInternshipTask = false;

    @Column(name = "rule_json", columnDefinition = "text")
    private String ruleJson;
}
