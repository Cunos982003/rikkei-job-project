package com.example.jobservice.candidatesearch.dto;
import com.example.jobservice.match.client.CandidateSkillScore;
import java.util.*;
public record PublicCandidate(UUID userId,String fullName,String avatarUrl,String title,String program,List<CandidateSkillScore> skills){}

