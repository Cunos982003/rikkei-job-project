package com.example.ai_career_service.repository;

import com.example.ai_career_service.model.AiConfig;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiConfigRepository extends JpaRepository<AiConfig, UUID> {
    Optional<AiConfig> findFirstByOrderByUpdatedAtDesc();
}
