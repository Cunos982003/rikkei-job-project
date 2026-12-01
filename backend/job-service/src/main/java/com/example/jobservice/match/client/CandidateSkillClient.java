package com.example.jobservice.match.client;

import com.example.jobservice.match.dto.CandidateSummaryDto;

import java.util.List;
import java.util.UUID;

public interface CandidateSkillClient {

    List<CandidateSkillScore> getSkills(UUID candidateUserId);

    List<UUID> getPublicCandidateUserIds();

    List<CandidateSummaryDto> getBatchSummaries(List<UUID> userIds);
}

