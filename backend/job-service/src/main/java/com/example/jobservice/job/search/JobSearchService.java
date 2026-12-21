package com.example.jobservice.job.search;

import com.example.jobservice.common.PageResult;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.service.MatchCalculator;
import com.example.jobservice.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class JobSearchService {

    private static final Logger log = LoggerFactory.getLogger(JobSearchService.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_MATCH_SORT_CANDIDATES = 1000;

    private final JdbcTemplate jdbcTemplate;
    private final CandidateSkillClient candidateSkillClient;

    public JobSearchService(JdbcTemplate jdbcTemplate, CandidateSkillClient candidateSkillClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.candidateSkillClient = candidateSkillClient;
    }

    public PageResult<Map<String, Object>> searchJobs(
            String q,
            String keyword,
            String position,
            String level,
            String type,
            String jobType,
            String city,
            String location,
            String skillIds,
            String status,
            String sort,
            int page,
            int size,
            UserPrincipal principal) {

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);

        String effectiveQuery = StringUtils.hasText(q) ? q : keyword;
        String effectiveType = StringUtils.hasText(type) ? type : jobType;

        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        // Bảo mật: danh sách công khai LUÔN chỉ trả PUBLIC + APPROVED, còn hạn (Asia/Ho_Chi_Minh), công ty không LOCKED
        where.append(" AND COALESCE(UPPER(j.visibility), 'PUBLIC') = 'PUBLIC' ");
        where.append(" AND UPPER(j.status) = 'APPROVED' ");
        where.append(" AND j.deadline >= ? ");
        params.add(java.sql.Date.valueOf(LocalDate.now(VIETNAM_ZONE)));
        where.append(" AND COALESCE(c.status, 'ACTIVE') <> 'LOCKED' ");

        if (StringUtils.hasText(effectiveQuery)) {
            String escaped = escapeLike(effectiveQuery.trim());
            String pattern = "%" + escaped + "%";
            where.append(" AND (LOWER(j.title) LIKE LOWER(?) ESCAPE '\\' OR LOWER(COALESCE(c.name, '')) LIKE LOWER(?) ESCAPE '\\') ");
            params.add(pattern);
            params.add(pattern);
        }

        if (StringUtils.hasText(position)) {
            String escaped = escapeLike(position.trim());
            where.append(" AND LOWER(COALESCE(j.position, '')) LIKE LOWER(?) ESCAPE '\\' ");
            params.add("%" + escaped + "%");
        }

        if (StringUtils.hasText(level)) {
            String normalizedLevel = level.trim().toUpperCase(Locale.ROOT);
            if ("MID".equals(normalizedLevel) || "MIDDLE".equals(normalizedLevel)) {
                where.append(" AND UPPER(j.level) IN ('MID', 'MIDDLE') ");
            } else {
                where.append(" AND UPPER(j.level) = ? ");
                params.add(normalizedLevel);
            }
        }

        if (StringUtils.hasText(effectiveType)) {
            where.append(" AND REPLACE(UPPER(j.type), '_', '') = ? ");
            params.add(effectiveType.trim().replace("_", "").toUpperCase(Locale.ROOT));
        }

        if (StringUtils.hasText(city)) {
            where.append(" AND LOWER(COALESCE(j.city, '')) = LOWER(?) ");
            params.add(city.trim());
        } else if (StringUtils.hasText(location)) {
            String escaped = escapeLike(location.trim());
            String loc = "%" + escaped + "%";
            where.append(" AND (LOWER(COALESCE(j.city, '')) LIKE LOWER(?) ESCAPE '\\' OR LOWER(COALESCE(j.address, '')) LIKE LOWER(?) ESCAPE '\\') ");
            params.add(loc);
            params.add(loc);
        }

        if (StringUtils.hasText(skillIds)) {
            List<String> tokens = Arrays.stream(skillIds.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.toUpperCase(Locale.ROOT))
                    .distinct()
                    .toList();
            if (!tokens.isEmpty()) {
                String placeholders = String.join(",", Collections.nCopies(tokens.size(), "?"));
                where.append(" AND EXISTS (SELECT 1 FROM job_skills js WHERE js.job_id = j.id AND (UPPER(COALESCE(js.skill_code, '')) IN (")
                        .append(placeholders)
                        .append(") OR UPPER(COALESCE(js.skill_id, '')) IN (")
                        .append(placeholders)
                        .append("))) ");
                params.addAll(tokens);
                params.addAll(tokens);
            }
        }

        String countSql = "SELECT COUNT(*) FROM jobs j LEFT JOIN companies c ON c.id = j.company_id " + where;
        Long totalObj = jdbcTemplate.queryForObject(countSql, Long.class, params.toArray());
        long total = totalObj != null ? totalObj : 0L;

        boolean isCandidate = isCandidate(principal);
        boolean wantMatchSort = "match".equalsIgnoreCase(sort != null ? sort.trim() : "");

        List<CandidateSkillScore> candidateSkills = null;
        boolean candidateSkillsLoaded = false;
        if (isCandidate && principal.getId() != null) {
            try {
                candidateSkills = candidateSkillClient.getSkills(principal.getId());
                if (candidateSkills == null) {
                    candidateSkills = Collections.emptyList();
                }
                candidateSkillsLoaded = true;
            } catch (Exception ex) {
                log.warn("Lỗi gọi CandidateSkillClient cho user {}: {}", principal.getId(), ex.getMessage());
                candidateSkillsLoaded = false;
            }
        }

        String baseSelect = """
                SELECT j.id, j.company_id, COALESCE(c.name, 'Doanh nghiệp đối tác') AS company_name,
                       c.logo_url AS company_logo_url,
                       j.title, j.description, j.requirements, j.level, j.type,
                       j.status, j.salary_min, j.salary_max, j.city, j.address, j.deadline, j.created_at,
                       j.position, j.benefits, j.quantity, j.work_mode
                FROM jobs j
                LEFT JOIN companies c ON c.id = j.company_id
                """ + where + " ORDER BY j.created_at DESC, j.id ASC LIMIT ? OFFSET ?";

        if (wantMatchSort && isCandidate && candidateSkillsLoaded) {
            List<Object> matchParams = new ArrayList<>(params);
            matchParams.add(MAX_MATCH_SORT_CANDIDATES);
            matchParams.add(0L);

            List<Map<String, Object>> candidateRows = jdbcTemplate.queryForList(baseSelect, matchParams.toArray());
            if (candidateRows.isEmpty()) {
                return PageResult.of(Collections.emptyList(), safePage, safeSize, total);
            }

            List<UUID> allJobIds = candidateRows.stream()
                    .map(r -> (UUID) getVal(r, "id"))
                    .toList();
            Map<UUID, List<JobSkill>> skillsByJob = loadJobSkillsBatch(allJobIds);

            final List<CandidateSkillScore> finalCandSkills = candidateSkills;
            List<ScoredRow> scoredRows = new ArrayList<>(candidateRows.size());
            for (Map<String, Object> row : candidateRows) {
                UUID jobId = (UUID) getVal(row, "id");
                List<JobSkill> jSkills = skillsByJob.getOrDefault(jobId, Collections.emptyList());
                MatchCalculator.MatchResult matchResult = MatchCalculator.computeMatch(jSkills, finalCandSkills);
                double scoreVal = matchResult.score() != null ? matchResult.score().doubleValue() : 0.0;
                Instant createdAt = toInstant(getVal(row, "created_at"));
                scoredRows.add(new ScoredRow(row, jSkills, scoreVal, createdAt, jobId));
            }

            scoredRows.sort(Comparator
                    .comparingDouble(ScoredRow::score).reversed()
                    .thenComparing(ScoredRow::createdAt, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(ScoredRow::id));

            int fromIndex = Math.min(safePage * safeSize, scoredRows.size());
            int toIndex = Math.min(fromIndex + safeSize, scoredRows.size());
            List<ScoredRow> pageRows = scoredRows.subList(fromIndex, toIndex);

            List<Map<String, Object>> items = new ArrayList<>(pageRows.size());
            for (ScoredRow sr : pageRows) {
                items.add(toJobPayload(sr.row(), sr.skills(), sr.score()));
            }
            return PageResult.of(items, safePage, safeSize, total);
        }

        // Mặc định sort=newest (hoặc fallback khi không phải CANDIDATE / client lỗi)
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(safeSize);
        pageParams.add((long) safePage * safeSize);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(baseSelect, pageParams.toArray());
        if (rows.isEmpty()) {
            return PageResult.of(Collections.emptyList(), safePage, safeSize, total);
        }

        List<UUID> jobIds = rows.stream()
                .map(r -> (UUID) getVal(r, "id"))
                .toList();
        Map<UUID, List<JobSkill>> skillsByJob = loadJobSkillsBatch(jobIds);

        List<Map<String, Object>> items = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            UUID jobId = (UUID) getVal(row, "id");
            List<JobSkill> jSkills = skillsByJob.getOrDefault(jobId, Collections.emptyList());
            Double matchScore = null;
            if (isCandidate && candidateSkillsLoaded) {
                MatchCalculator.MatchResult matchResult = MatchCalculator.computeMatch(jSkills, candidateSkills);
                matchScore = matchResult.score() != null ? matchResult.score().doubleValue() : 0.0;
            }
            items.add(toJobPayload(row, jSkills, matchScore));
        }

        return PageResult.of(items, safePage, safeSize, total);
    }

    private Map<UUID, List<JobSkill>> loadJobSkillsBatch(List<UUID> jobIds) {
        if (jobIds == null || jobIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String placeholders = String.join(",", Collections.nCopies(jobIds.size(), "?"));
        String sql = "SELECT js.job_id, js.skill_id, js.skill_code, js.skill_name, js.min_score, js.required " +
                "FROM job_skills js WHERE js.job_id IN (" + placeholders + ") " +
                "ORDER BY js.required DESC, js.skill_name ASC";

        List<Map<String, Object>> skillRows = jdbcTemplate.queryForList(sql, jobIds.toArray());
        Map<UUID, List<JobSkill>> map = new HashMap<>();
        for (Map<String, Object> sr : skillRows) {
            UUID jobId = (UUID) getVal(sr, "job_id");
            String skillId = (String) getVal(sr, "skill_id");
            String skillCode = (String) getVal(sr, "skill_code");
            String skillName = (String) getVal(sr, "skill_name");
            Boolean required = toBoolean(getVal(sr, "required"));
            Integer minScore = toInteger(getVal(sr, "min_score"));

            JobSkill js = new JobSkill(
                    jobId,
                    skillId,
                    skillCode,
                    skillName != null ? skillName : "",
                    required != null ? required : true,
                    minScore != null ? minScore : 0);
            map.computeIfAbsent(jobId, k -> new ArrayList<>()).add(js);
        }
        return map;
    }

    private Map<String, Object> toJobPayload(Map<String, Object> row, List<JobSkill> skillEntities, Double matchScore) {
        UUID id = (UUID) getVal(row, "id");
        UUID companyId = (UUID) getVal(row, "company_id");

        List<String> requiredSkills = new ArrayList<>();
        List<Map<String, Object>> jobSkills = new ArrayList<>(skillEntities.size());
        for (JobSkill jsEntity : skillEntities) {
            String skillName = jsEntity.getSkillName();
            String skillCode = jsEntity.getSkillCode();
            String skillIdCol = jsEntity.getSkillId();
            String effectiveSkillCode = StringUtils.hasText(skillCode) ? skillCode : skillIdCol;
            String effectiveSkillId = StringUtils.hasText(skillIdCol) ? skillIdCol : skillCode;
            boolean isMandatory = jsEntity.isRequired();
            int minScore = jsEntity.getMinScore();

            if (isMandatory) {
                requiredSkills.add(StringUtils.hasText(skillName) ? skillName : effectiveSkillCode);
            }

            Map<String, Object> js = new LinkedHashMap<>();
            js.put("skillId", effectiveSkillId);
            js.put("skillCode", effectiveSkillCode);
            js.put("skillName", skillName);
            js.put("minScore", minScore);
            js.put("isMandatory", isMandatory);
            js.put("required", isMandatory);
            jobSkills.add(js);
        }

        if (requiredSkills.isEmpty() && !jobSkills.isEmpty()) {
            for (Map<String, Object> js : jobSkills) {
                Object name = js.get("skillName");
                requiredSkills.add(name != null ? name.toString() : (String) js.get("skillId"));
            }
        }

        String city = (String) getVal(row, "city");
        String address = (String) getVal(row, "address");
        String locationStr = city != null ? city.trim() : null;
        if (StringUtils.hasText(address)) {
            locationStr = (locationStr != null && !locationStr.isBlank())
                    ? address.trim() + ", " + locationStr
                    : address.trim();
        }

        Object levelVal = getVal(row, "level");
        Object typeVal = getVal(row, "type");
        Object statusVal = getVal(row, "status");
        Object workModeVal = getVal(row, "work_mode");

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("companyId", companyId);
        item.put("companyName", getVal(row, "company_name"));
        item.put("companyLogoUrl", getVal(row, "company_logo_url"));
        item.put("title", getVal(row, "title"));
        item.put("description", getVal(row, "description"));
        item.put("requirements", getVal(row, "requirements"));
        item.put("position", getVal(row, "position"));
        item.put("benefits", getVal(row, "benefits"));
        item.put("quantity", toInteger(getVal(row, "quantity")));
        item.put("workMode", workModeVal != null ? workModeVal.toString() : null);
        item.put("experienceLevel", levelVal != null ? levelVal.toString() : null);
        item.put("level", levelVal != null ? levelVal.toString() : null);
        item.put("jobType", formatJobType(typeVal));
        item.put("status", statusVal != null ? statusVal.toString() : null);
        item.put("salaryMin", toDouble(getVal(row, "salary_min")));
        item.put("salaryMax", toDouble(getVal(row, "salary_max")));
        item.put("location", locationStr);
        item.put("workLocation", locationStr);
        item.put("expiresAt", deadlineToExpiresAt(getVal(row, "deadline")));
        item.put("createdAt", toInstant(getVal(row, "created_at")));
        item.put("requiredSkills", requiredSkills);
        item.put("jobSkills", jobSkills);
        item.put("hrEmails", Collections.emptyList());
        item.put("matchScore", matchScore);
        return item;
    }

    private boolean isCandidate(UserPrincipal principal) {
        if (principal == null || principal.getRole() == null) {
            return false;
        }
        String role = principal.getRole().trim().toUpperCase(Locale.ROOT);
        return "CANDIDATE".equals(role) || "ROLE_CANDIDATE".equals(role);
    }

    private String escapeLike(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private String formatJobType(Object typeObj) {
        if (typeObj == null) {
            return null;
        }
        String t = typeObj.toString().trim().toUpperCase(Locale.ROOT).replace("_", "");
        return switch (t) {
            case "FULLTIME" -> "FULL_TIME";
            case "PARTTIME" -> "PART_TIME";
            case "INTERNSHIP" -> "INTERNSHIP";
            default -> typeObj.toString();
        };
    }

    private Instant deadlineToExpiresAt(Object deadlineObj) {
        if (deadlineObj == null) {
            return null;
        }
        LocalDate date;
        if (deadlineObj instanceof LocalDate ld) {
            date = ld;
        } else if (deadlineObj instanceof java.sql.Date sd) {
            date = sd.toLocalDate();
        } else if (deadlineObj instanceof java.util.Date ud) {
            date = ud.toInstant().atZone(VIETNAM_ZONE).toLocalDate();
        } else {
            try {
                date = LocalDate.parse(deadlineObj.toString());
            } catch (Exception e) {
                return null;
            }
        }
        return date.plusDays(1).atStartOfDay(VIETNAM_ZONE).toInstant();
    }

    private Object getVal(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        if (map.containsKey(key)) {
            return map.get(key);
        }
        if (map.containsKey(key.toUpperCase(Locale.ROOT))) {
            return map.get(key.toUpperCase(Locale.ROOT));
        }
        if (map.containsKey(key.toLowerCase(Locale.ROOT))) {
            return map.get(key.toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private Boolean toBoolean(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof Number n) {
            return n.intValue() != 0;
        }
        return Boolean.valueOf(val.toString());
    }

    private Integer toInteger(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(val.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private Double toDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd.doubleValue();
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant();
        }
        if (value instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof java.time.ZonedDateTime zdt) {
            return zdt.toInstant();
        }
        if (value instanceof java.time.LocalDateTime ldt) {
            return ldt.atZone(VIETNAM_ZONE).toInstant();
        }
        if (value instanceof java.util.Date d) {
            return d.toInstant();
        }
        return null;
    }

    private record ScoredRow(
            Map<String, Object> row,
            List<JobSkill> skills,
            double score,
            Instant createdAt,
            UUID id) {
    }
}

