package com.example.ai_career_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Immutable daily quota counter for AI interview practice creation so deleting
 * saved practice sessions cannot reset daily rate limits.
 */
@Entity
@Table(name = "ai_practice_usage")
@Getter
@Setter
@NoArgsConstructor
public class AiPracticeUsage {

    @EmbeddedId
    private AiUsageId id;

    @Column(name = "count", nullable = false)
    private int count;

    public AiPracticeUsage(UUID userId, LocalDate date, int count) {
        this.id = new AiUsageId(userId, date);
        this.count = count;
    }
}
