package com.example.recruitment_service.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.example.recruitment_service.entity.InterviewRoundScoreEdit;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewRoundScoreEditRepository extends JpaRepository<InterviewRoundScoreEdit, UUID> {
    List<InterviewRoundScoreEdit> findByRoundIdOrderByCreatedAtDesc(UUID roundId);

    List<InterviewRoundScoreEdit> findByRoundIdInOrderByCreatedAtDesc(Collection<UUID> roundIds);
}
