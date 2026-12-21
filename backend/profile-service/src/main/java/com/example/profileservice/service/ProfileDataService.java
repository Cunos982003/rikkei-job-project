package com.example.profileservice.service;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.dto.CVDto;
import com.example.profileservice.dto.SkillProfileResponse;
import com.example.profileservice.entity.*;
import com.example.profileservice.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileDataService {

    private final CandidateProfileRepository candidateProfileRepository;
    private final EducationRepository educationRepository;
    private final PortfolioProjectRepository portfolioProjectRepository;
    private final CertificateRepository certificateRepository;
    private final AssessmentServiceClient assessmentServiceClient;
    private final JdbcTemplate jdbcTemplate;

    // Date formatter for Vietnamese format
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public CVDto.PersonalInfoPreview getPersonalInfo(UUID userId) {
        CandidateProfile profile = candidateProfileRepository.findByUserId(userId).orElse(null);
        if (profile == null) {
            return CVDto.PersonalInfoPreview.builder().build();
        }
        return CVDto.PersonalInfoPreview.builder()
                .fullName(profile.getFullName())
                .email(profile.getEmail())
                .phone(profile.getPhone())
                .address(profile.getAddress())
                .dob(profile.getDob() != null ? profile.getDob().format(DATE_FORMATTER) : null)
                .gender(profile.getGender())
                .headline(profile.getHeadline())
                .build();
    }

    public CVDto.ProfileHeader getProfileHeader(UUID userId) {
        CandidateProfile profile = candidateProfileRepository.findByUserId(userId).orElse(null);
        if (profile == null) {
            return CVDto.ProfileHeader.builder().build();
        }
        List<PortfolioProject> projects = portfolioProjectRepository.findByUserIdOrderBySortOrderAsc(userId);
        String githubUrl = projects.stream()
                .map(PortfolioProject::getRepoUrl)
                .filter(url -> url != null && !url.isBlank())
                .findFirst()
                .orElse(null);
        String portfolioUrl = projects.stream()
                .map(PortfolioProject::getDemoUrl)
                .filter(url -> url != null && !url.isBlank())
                .findFirst()
                .orElse(null);

        return CVDto.ProfileHeader.builder()
                .fullName(profile.getFullName())
                .avatarUrl(profile.getAvatarUrl())
                .email(profile.getEmail())
                .phone(profile.getPhone())
                .address(profile.getAddress())
                .dob(profile.getDob() != null ? profile.getDob().format(DATE_FORMATTER) : null)
                .gender(profile.getGender())
                .headline(profile.getHeadline())
                .program(profile.getProgram())
                .classCode(profile.getClassCode())
                .courseName(profile.getCourseName())
                .githubUrl(githubUrl)
                .portfolioUrl(portfolioUrl)
                .build();
    }

    public List<String> getAllSkillIds(UUID userId) {
        return assessmentServiceClient.getUserSkills(userId).stream()
                .map(s -> s.skillId().toString())
                .collect(Collectors.toList());
    }

    public List<String> getAllEducationIds(UUID userId) {
        return educationRepository.findByUserId(userId).stream()
                .map(e -> e.getId().toString())
                .collect(Collectors.toList());
    }

    public List<String> getAllProjectIds(UUID userId) {
        return portfolioProjectRepository.findByUserIdOrderBySortOrderAsc(userId).stream()
                .filter(PortfolioProject::isVisible)
                .map(p -> p.getId().toString())
                .collect(Collectors.toList());
    }

    public List<String> getAllCertificateIds(UUID userId) {
        return certificateRepository.findByUserId(userId).stream()
                .map(c -> c.getId().toString())
                .collect(Collectors.toList());
    }

    public List<String> getAllBadgeIds(UUID userId) {
        return assessmentServiceClient.getUserBadges(userId).stream()
                .filter(b -> b.granted() && b.id() != null)
                .map(b -> b.id().toString())
                .collect(Collectors.toList());
    }

    public List<String> getAllInternshipIds(UUID userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id FROM internships WHERE user_id = ? AND COALESCE(status, 'ACTIVE') <> 'REMOVED' ORDER BY start_date DESC NULLS LAST",
                userId);
        return rows.stream()
                .map(r -> r.get("id"))
                .filter(Objects::nonNull)
                .map(Object::toString)
                .collect(Collectors.toList());
    }

    public List<CVDto.EducationPreview> getEducation(UUID userId, List<UUID> itemIds) {
        List<Education> allEducations = educationRepository.findByUserId(userId);
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> idSet = new HashSet<>(itemIds);
        return allEducations.stream()
                .filter(e -> idSet.contains(e.getId()))
                .map(this::toEducationPreview)
                .collect(Collectors.toList());
    }

    public List<CVDto.ProjectPreview> getProjects(UUID userId, List<UUID> itemIds) {
        List<PortfolioProject> allProjects = portfolioProjectRepository.findByUserIdOrderBySortOrderAsc(userId);
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> idSet = new HashSet<>(itemIds);
        return allProjects.stream()
                .filter(p -> idSet.contains(p.getId()))
                .map(this::toProjectPreview)
                .collect(Collectors.toList());
    }

    public List<CVDto.CertificatePreview> getCertificates(UUID userId, List<UUID> itemIds) {
        List<Certificate> allCertificates = certificateRepository.findByUserId(userId);
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> idSet = new HashSet<>(itemIds);
        return allCertificates.stream()
                .filter(c -> idSet.contains(c.getId()))
                .map(this::toCertificatePreview)
                .collect(Collectors.toList());
    }

    public List<CVDto.BadgePreview> getBadges(UUID userId, List<UUID> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> idSet = new HashSet<>(itemIds);
        return assessmentServiceClient.getUserBadges(userId).stream()
                .filter(b -> b.granted() && b.id() != null && idSet.contains(b.id()))
                .map(this::toBadgePreview)
                .collect(Collectors.toList());
    }

    public List<CVDto.SkillPreview> getSkills(UUID userId, List<UUID> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> idSet = new HashSet<>(itemIds);
        return assessmentServiceClient.getUserSkills(userId).stream()
                .filter(s -> idSet.contains(s.skillId()))
                .map(this::toSkillPreview)
                .collect(Collectors.toList());
    }

    public List<CVDto.InternshipPreview> getInternships(UUID userId, List<UUID> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }

        String placeholders = itemIds.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT i.* FROM internships i WHERE i.user_id = ? AND COALESCE(i.status, 'ACTIVE') <> 'REMOVED' AND i.id IN (" + placeholders + ")";

        List<Object> params = new ArrayList<>();
        params.add(userId);
        params.addAll(itemIds);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params.toArray());
        if (rows.isEmpty()) {
            return List.of();
        }

        List<UUID> internshipIds = rows.stream()
                .map(r -> (UUID) r.get("id"))
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, List<Map<String, Object>>> tasksByInternship = new HashMap<>();
        if (!internshipIds.isEmpty()) {
            String taskPlaceholders = internshipIds.stream().map(id -> "?").collect(Collectors.joining(","));
            String taskSql = "SELECT internship_id, title, accepted_score, accepted_at FROM internship_tasks "
                    + "WHERE internship_id IN (" + taskPlaceholders + ") ORDER BY accepted_at";
            List<Map<String, Object>> taskRows = jdbcTemplate.queryForList(taskSql, internshipIds.toArray());
            for (Map<String, Object> taskRow : taskRows) {
                UUID iid = (UUID) taskRow.get("internship_id");
                if (iid != null) {
                    tasksByInternship.computeIfAbsent(iid, k -> new ArrayList<>()).add(taskRow);
                }
            }
        }

        return rows.stream()
                .map(row -> toInternshipPreview(row, tasksByInternship.getOrDefault((UUID) row.get("id"), List.of())))
                .collect(Collectors.toList());
    }

    public CVDto.SummaryPreview getSummary(UUID userId) {
        CandidateProfile profile = candidateProfileRepository.findByUserId(userId).orElse(null);
        return CVDto.SummaryPreview.builder()
                .summary(profile != null ? profile.getSummary() : null)
                .build();
    }

    private CVDto.EducationPreview toEducationPreview(Education e) {
        return CVDto.EducationPreview.builder()
                .id(e.getId())
                .school(e.getSchool())
                .major(e.getMajor())
                .fromDate(e.getFromDate() != null ? e.getFromDate().format(DATE_FORMATTER) : null)
                .toDate(e.getToDate() != null ? e.getToDate().format(DATE_FORMATTER) : null)
                .gpa(e.getGpa() != null ? e.getGpa().toString() : null)
                .note(e.getNote())
                .build();
    }

    private CVDto.ProjectPreview toProjectPreview(PortfolioProject p) {
        return CVDto.ProjectPreview.builder()
                .id(p.getId())
                .name(p.getName())
                .role(p.getRole())
                .description(p.getDescription())
                .techStack(p.getTechStack())
                .repoUrl(p.getRepoUrl())
                .demoUrl(p.getDemoUrl())
                .startDate(p.getStartDate() != null ? p.getStartDate().format(DATE_FORMATTER) : null)
                .endDate(p.getEndDate() != null ? p.getEndDate().format(DATE_FORMATTER) : null)
                .build();
    }

    private CVDto.CertificatePreview toCertificatePreview(Certificate c) {
        return CVDto.CertificatePreview.builder()
                .id(c.getId())
                .name(c.getName())
                .issuer(c.getIssuer())
                .issuedAt(c.getIssuedAt() != null ? c.getIssuedAt().format(DATE_FORMATTER) : null)
                .expiresAt(c.getExpiresAt() != null ? c.getExpiresAt().format(DATE_FORMATTER) : null)
                .build();
    }

    private CVDto.BadgePreview toBadgePreview(AssessmentServiceClient.BadgeSummaryItem b) {
        String ruleDesc = b.ruleDescription() != null ? b.ruleDescription().trim() : "";
        String reason = b.grantReason() != null ? b.grantReason().trim() : "";
        String description;
        if (!ruleDesc.isEmpty() && !reason.isEmpty() && !reason.equalsIgnoreCase(ruleDesc)) {
            description = ruleDesc + " (" + reason + ")";
        } else {
            description = !ruleDesc.isEmpty() ? ruleDesc : reason;
        }
        String grantedAtFormatted = b.grantedAt() != null
                ? b.grantedAt().atZoneSameInstant(VIETNAM_ZONE).format(DATE_FORMATTER)
                : null;
        return CVDto.BadgePreview.builder()
                .id(b.id())
                .code(b.code())
                .name(b.name())
                .icon(b.icon())
                .description(description.isEmpty() ? null : description)
                .grantedAt(grantedAtFormatted)
                .build();
    }

    private CVDto.SkillPreview toSkillPreview(SkillProfileResponse ss) {
        boolean hasVerified = ss.verifiedScore() != null;
        return CVDto.SkillPreview.builder()
                .skillId(ss.skillId())
                .skillName(ss.skillName())
                .level(ss.level())
                .verifiedScore(ss.verifiedScore())
                .selfScore(ss.selfScore())
                .verificationStatus(hasVerified ? "Đã xác thực" : "Tự khai")
                .build();
    }

    private CVDto.InternshipPreview toInternshipPreview(Map<String, Object> row, List<Map<String, Object>> tasks) {
        List<CVDto.InternshipTaskPreview> taskPreviews = tasks != null ? tasks.stream()
                .map(t -> CVDto.InternshipTaskPreview.builder()
                        .title((String) t.get("title"))
                        .acceptedScore(t.get("accepted_score") != null ? t.get("accepted_score").toString() : null)
                        .acceptedAt(t.get("accepted_at") != null ? t.get("accepted_at").toString() : null)
                        .build())
                .collect(Collectors.toList()) : List.of();

        return CVDto.InternshipPreview.builder()
                .id((UUID) row.get("id"))
                .batchName((String) row.get("batch_name"))
                .topicName((String) row.get("topic_name"))
                .groupName((String) row.get("group_name"))
                .startDate(row.get("start_date") != null ? row.get("start_date").toString() : null)
                .endDate(row.get("end_date") != null ? row.get("end_date").toString() : null)
                .finalScore(row.get("final_score") != null ? row.get("final_score").toString() : null)
                .tasks(taskPreviews)
                .build();
    }
}