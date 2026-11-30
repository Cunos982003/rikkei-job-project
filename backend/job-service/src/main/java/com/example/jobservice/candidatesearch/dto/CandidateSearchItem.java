package com.example.jobservice.candidatesearch.dto;

import com.example.jobservice.invitation.domain.InvitationStatus;
import com.example.jobservice.match.dto.MatchSkillItem;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CandidateSearchItem(UUID userId, String fullName, String avatarUrl, String title, String program,
                                  BigDecimal score, boolean belowMinimum, List<MatchSkillItem> met,
                                  List<MatchSkillItem> missing, boolean shortlisted, InvitationStatus invitationStatus) {}

