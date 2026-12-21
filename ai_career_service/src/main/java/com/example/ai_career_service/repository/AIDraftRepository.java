package com.example.ai_career_service.repository;

import com.example.ai_career_service.enums.AIDraftStatus;
import com.example.ai_career_service.model.AIDraft;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AIDraftRepository extends JpaRepository<AIDraft, UUID> {

    Optional<AIDraft> findByIdAndUserId(UUID id, UUID userId);

    List<AIDraft> findAllByCvIdAndUserIdOrderByCreatedAtDesc(UUID cvId, UUID userId);

    @Modifying
    @Query("UPDATE AIDraft d SET d.status = :nextStatus WHERE d.id = :id AND d.userId = :userId AND d.status = :expectedStatus")
    int updateStatusIfMatches(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("expectedStatus") AIDraftStatus expectedStatus,
            @Param("nextStatus") AIDraftStatus nextStatus);
}
