package com.example.profileservice.repository;

import com.example.profileservice.entity.CandidateCompositeScore;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CandidateCompositeScoreRepository extends JpaRepository<CandidateCompositeScore, UUID> {
    List<CandidateCompositeScore> findByUserIdIn(List<UUID> userIds);
}
