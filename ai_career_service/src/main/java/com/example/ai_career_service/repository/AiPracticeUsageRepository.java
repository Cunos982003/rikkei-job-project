package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.AiPracticeUsage;
import com.example.ai_career_service.model.AiUsageId;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiPracticeUsageRepository extends JpaRepository<AiPracticeUsage, AiUsageId> {

    Optional<AiPracticeUsage> findByIdUserIdAndIdDate(UUID userId, LocalDate date);

    @Modifying
    @Query("UPDATE AiPracticeUsage u SET u.count = u.count + 1 WHERE u.id.userId = :userId AND u.id.date = :date AND u.count < :limit")
    int incrementIfBelowLimit(@Param("userId") UUID userId, @Param("date") LocalDate date, @Param("limit") int limit);

    @Modifying
    @Query("UPDATE AiPracticeUsage u SET u.count = u.count - 1 WHERE u.id.userId = :userId AND u.id.date = :date AND u.count > 0")
    int decrementIfPositive(@Param("userId") UUID userId, @Param("date") LocalDate date);
}
