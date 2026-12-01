package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.AiDraftUsage;
import com.example.ai_career_service.model.AiUsageId;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiDraftUsageRepository extends JpaRepository<AiDraftUsage, AiUsageId> {

    Optional<AiDraftUsage> findByIdUserIdAndIdDate(UUID userId, LocalDate date);
}
