package com.example.profileservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CandidateSummaryDto {
    private UUID userId;
    private String fullName;
    private String headline;
    private String avatarUrl;
    private String program;
    private Integer overallScore;
    private List<SkillItemDto> skills;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SkillItemDto {
        private String name;
        private Integer score;
        private String level;
        private Boolean verified;
    }
}
