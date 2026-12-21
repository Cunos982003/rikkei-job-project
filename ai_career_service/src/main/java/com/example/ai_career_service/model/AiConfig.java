package com.example.ai_career_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ai_config")
@Getter
@Setter
@NoArgsConstructor
public class AiConfig {

    public static final UUID DEFAULT_CONFIG_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Id
    @Column(nullable = false)
    private UUID id;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(nullable = false, length = 120)
    private String model;

    @Column(nullable = false)
    private double temperature;

    @Column(name = "max_tokens", nullable = false)
    private int maxTokens;

    @Column(name = "daily_limit_per_user", nullable = false)
    private int dailyLimitPerUser;

    @Column(name = "practice_question_seconds", nullable = false)
    private int practiceQuestionSeconds = 300;

    @Column(name = "practice_daily_limit", nullable = false)
    private int practiceDailyLimit = 5;

    @Column(name = "draft_daily_limit", nullable = false)
    private int draftDailyLimit = 30;

    @Column(name = "draft_max_per_cv", nullable = false)
    private int draftMaxPerCv = 5;

    @Column(name = "log_retention_days", nullable = false)
    private int logRetentionDays = 90;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
