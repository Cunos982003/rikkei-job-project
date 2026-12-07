package com.example.ai_career_service.integration;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record RecommendationSnapshot(
        String profileRevision,
        List<VerifiedSkill> verifiedSkills,
        List<EligibleJob> eligibleJobs) {

    public RecommendationSnapshot {
        profileRevision = Objects.requireNonNull(profileRevision, "profileRevision");
        verifiedSkills = List.copyOf(verifiedSkills);
        eligibleJobs = List.copyOf(eligibleJobs);
    }

    public record VerifiedSkill(String skillCode, String skillId, String name, int index) {
        public VerifiedSkill {
            requireSkillName(name);
            requireIndex(index);
        }

        public VerifiedSkill(String name, int index) {
            this(null, null, name, index);
        }
    }

    public record EligibleJob(
            UUID jobId,
            String title,
            String companyName,
            String jobRevision,
            List<SkillRequirement> requirements) {
        public EligibleJob {
            jobId = Objects.requireNonNull(jobId, "jobId");
            jobRevision = Objects.requireNonNull(jobRevision, "jobRevision");
            requirements = List.copyOf(requirements);
        }

        public EligibleJob(
                UUID jobId,
                String jobRevision,
                List<SkillRequirement> requirements) {
            this(jobId, null, null, jobRevision, requirements);
        }
    }

    public record SkillRequirement(
            String skillCode,
            String skillId,
            String name,
            int requiredIndex,
            RequirementType type) {
        public SkillRequirement {
            requireSkillName(name);
            requireIndex(requiredIndex);
            type = Objects.requireNonNull(type, "type");
        }

        public SkillRequirement(String name, int requiredIndex, RequirementType type) {
            this(null, null, name, requiredIndex, type);
        }
    }

    public enum RequirementType {
        REQUIRED,
        PREFERRED
    }

    private static void requireSkillName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Skill name must not be blank");
        }
    }

    private static void requireIndex(int index) {
        if (index < 0 || index > 100) {
            throw new IllegalArgumentException("Skill index must be between 0 and 100");
        }
    }
}
