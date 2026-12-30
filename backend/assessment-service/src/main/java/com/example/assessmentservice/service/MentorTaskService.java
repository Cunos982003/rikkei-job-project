package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.client.ProfileServiceClient.InternshipTaskRow;
import com.example.assessmentservice.client.ProfileServiceClient.MentorInternshipRow;
import com.example.assessmentservice.client.RecruitmentInternalClient;
import com.example.assessmentservice.client.RecruitmentInternalClient.MentorInterviewRoundItem;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.dto.MentorTaskDto.*;
import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.security.JwtTokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MentorTaskService {

    private final JdbcTemplate jdbcTemplate;
    private final EvaluationRepository evaluationRepository;
    private final EvaluationTemplateRepository templateRepository;
    private final ProfileServiceClient profileServiceClient;
    private final RecruitmentInternalClient recruitmentInternalClient;

    @Autowired(required = false)
    private AuthClient authClient;

    @Autowired(required = false)
    private JwtTokenProvider jwtTokenProvider;

    @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken;

    public MentorTaskService(
            JdbcTemplate jdbcTemplate,
            EvaluationRepository evaluationRepository,
            EvaluationTemplateRepository templateRepository,
            ProfileServiceClient profileServiceClient,
            RecruitmentInternalClient recruitmentInternalClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.evaluationRepository = evaluationRepository;
        this.templateRepository = templateRepository;
        this.profileServiceClient = profileServiceClient;
        this.recruitmentInternalClient = recruitmentInternalClient;
    }

    @Transactional(readOnly = true)
    public MentorEvaluationTasksResponse getEvaluationTasks(UUID mentorId, String context, String batchId) {
        return getEvaluationTasks(mentorId, null, context, batchId);
    }

    @Transactional(readOnly = true)
    public MentorEvaluationTasksResponse getEvaluationTasks(
            UUID mentorId,
            String mentorEmailHint,
            String context,
            String batchId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String normalizedContext = normalizeOptionalContext(context);
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);

        List<Evaluation> mentorEvaluations = evaluationRepository.findDetailedByMentorId(mentorId);
        Map<String, Evaluation> internEvalMap = new HashMap<>();
        Map<UUID, Evaluation> interviewEvalMap = new HashMap<>();
        for (Evaluation ev : mentorEvaluations) {
            if (Evaluation.CONTEXT_INTERNSHIP.equalsIgnoreCase(ev.getContext()) && ev.getUserId() != null) {
                String key = internKey(ev.getUserId(), ev.getBatchId());
                internEvalMap.putIfAbsent(key, ev);
            } else if (Evaluation.CONTEXT_INTERVIEW.equalsIgnoreCase(ev.getContext()) && ev.getInterviewRoundId() != null) {
                interviewEvalMap.putIfAbsent(ev.getInterviewRoundId(), ev);
            }
        }

        List<EvaluationTemplate> activeTemplates = templateRepository.findAllActiveWithCriteriaOrderByNameAsc();
        UUID defaultInternTemplateId = findDefaultTemplateId(activeTemplates, Evaluation.CONTEXT_INTERNSHIP);
        UUID defaultInterviewTemplateId = findDefaultTemplateId(activeTemplates, Evaluation.CONTEXT_INTERVIEW);

        List<MentorEvaluationTaskItem> items = new ArrayList<>();
        Map<String, BatchOptionDto> batchOptions = new LinkedHashMap<>();

        if (normalizedContext == null || Evaluation.CONTEXT_INTERNSHIP.equals(normalizedContext)) {
            if (StringUtils.hasText(mentorEmail)) {
                List<InternshipRow> internRows = loadMentorInternships(mentorEmail, true);
                for (InternshipRow row : internRows) {
                    if (StringUtils.hasText(row.batchId())) {
                        batchOptions.putIfAbsent(
                                row.batchId(),
                                new BatchOptionDto(row.batchId(), StringUtils.hasText(row.batchName()) ? row.batchName() : row.batchId())
                        );
                    }
                    if (StringUtils.hasText(batchId) && !batchId.trim().equals(row.batchId())) {
                        continue;
                    }
                    Evaluation existing = internEvalMap.get(internKey(row.userId(), row.batchId()));
                    if (existing == null) {
                        existing = internEvalMap.get(internKey(row.userId(), null));
                    }
                    String status = existing != null ? existing.getStatus() : "PENDING";
                    items.add(new MentorEvaluationTaskItem(
                            "intern:" + row.internshipId(),
                            existing != null ? existing.getId() : null,
                            existing != null && existing.getTemplate() != null
                                    ? existing.getTemplate().getId()
                                    : defaultInternTemplateId,
                            row.userId(),
                            resolveCandidateDisplayName(row.fullName(), row.email(), row.userId()),
                            row.email(),
                            Evaluation.CONTEXT_INTERNSHIP,
                            row.batchId(),
                            StringUtils.hasText(row.batchName()) ? row.batchName() : row.batchId(),
                            row.topicName(),
                            null,
                            row.endDate() != null ? row.endDate() : null,
                            status,
                            existing != null ? existing.getPeriodLabel() : null,
                            MentorEvaluationService.computeWeightedAverageScore(existing),
                            isInternshipOverdue(row.endDate(), status),
                            normalizeInternshipStatus(row.internshipStatus())
                    ));
                }
            }
        }

        if (normalizedContext == null || Evaluation.CONTEXT_INTERVIEW.equals(normalizedContext)) {
            if (StringUtils.hasText(mentorEmail)) {
                List<MentorInterviewRoundItem> rounds = recruitmentInternalClient.getMentorInterviewRounds(mentorEmail);
                Set<UUID> candidateIds = rounds.stream()
                        .map(MentorInterviewRoundItem::candidateUserId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                Map<UUID, CandidateSummary> profileByUserId = candidateIds.isEmpty()
                        ? Map.of()
                        : profileServiceClient.getCandidateSummaries(candidateIds);

                for (MentorInterviewRoundItem round : rounds) {
                    if (round.candidateUserId() == null) continue;
                    CandidateSummary cp = profileByUserId.get(round.candidateUserId());
                    Evaluation existing = interviewEvalMap.get(round.interviewRoundId());
                    String status = existing != null ? existing.getStatus() : "PENDING";
                    String roundLabel = (round.roundNo() != null ? "Vòng " + round.roundNo() + " - " : "")
                            + (StringUtils.hasText(round.roundName()) ? round.roundName() : "Phỏng vấn");
                    String deadline = round.scheduledAt() != null
                            ? round.scheduledAt().toString()
                            : (round.slotsResponseDeadline() != null ? round.slotsResponseDeadline().toString() : null);

                    items.add(new MentorEvaluationTaskItem(
                            "round:" + round.interviewRoundId(),
                            existing != null ? existing.getId() : null,
                            existing != null && existing.getTemplate() != null
                                    ? existing.getTemplate().getId()
                                    : defaultInterviewTemplateId,
                            round.candidateUserId(),
                            resolveCandidateDisplayName(
                                    cp != null ? cp.fullName() : null,
                                    cp != null && StringUtils.hasText(cp.email()) ? cp.email() : round.candidateEmail(),
                                    round.candidateUserId()),
                            cp != null && StringUtils.hasText(cp.email()) ? cp.email() : round.candidateEmail(),
                            Evaluation.CONTEXT_INTERVIEW,
                            null,
                            roundLabel,
                            null,
                            round.interviewRoundId(),
                            deadline,
                            status,
                            existing != null ? existing.getPeriodLabel() : null,
                            MentorEvaluationService.computeWeightedAverageScore(existing),
                            isDeadlineOverdue(deadline, status),
                            null
                    ));
                }
            }
        }

        long remainingCount = items.stream()
                .filter(item -> !"SUBMITTED".equalsIgnoreCase(item.status()))
                .count();

        return new MentorEvaluationTasksResponse(
                items,
                new ArrayList<>(batchOptions.values()),
                remainingCount,
                items.size()
        );
    }

    @Transactional(readOnly = true)
    public List<MentorStudentItemDto> getMentorStudents(UUID mentorId) {
        return getMentorStudents(mentorId, null);
    }

    @Transactional(readOnly = true)
    public List<MentorStudentItemDto> getMentorStudents(UUID mentorId, String mentorEmailHint) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        if (!StringUtils.hasText(mentorEmail)) {
            return List.of();
        }

        List<Evaluation> mentorEvaluations = evaluationRepository.findDetailedByMentorId(mentorId);
        Map<String, List<Evaluation>> internEvalListMap = new HashMap<>();
        for (Evaluation ev : mentorEvaluations) {
            if (Evaluation.CONTEXT_INTERNSHIP.equalsIgnoreCase(ev.getContext()) && ev.getUserId() != null) {
                internEvalListMap.computeIfAbsent(internKey(ev.getUserId(), ev.getBatchId()), k -> new ArrayList<>()).add(ev);
            }
        }

        List<InternshipRow> rows = loadMentorInternships(mentorEmail);
        return rows.stream().map(row -> {
            List<Evaluation> matchingEvals = internEvalListMap.getOrDefault(internKey(row.userId(), row.batchId()), List.of());
            if (matchingEvals.isEmpty()) {
                matchingEvals = internEvalListMap.getOrDefault(internKey(row.userId(), null), List.of());
            }
            Evaluation primaryEval = matchingEvals.stream()
                    .filter(e -> Evaluation.STATUS_DRAFT.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(matchingEvals.isEmpty() ? null : matchingEvals.get(0));
            Evaluation latestSubmitted = matchingEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(null);

            Evaluation scoreSource = latestSubmitted != null ? latestSubmitted : primaryEval;
            String status = primaryEval != null ? primaryEval.getStatus() : "PENDING";
            int submittedCount = (int) matchingEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .count();
            int total = row.totalTasks();
            int accepted = row.acceptedTasks();
            int percent = total > 0 ? Math.min(100, Math.round((accepted * 100f) / total)) : 0;
            return new MentorStudentItemDto(
                    row.internshipId(),
                    row.userId(),
                    resolveCandidateDisplayName(row.fullName(), row.email(), row.userId()),
                    row.email(),
                    row.batchId(),
                    StringUtils.hasText(row.batchName()) ? row.batchName() : row.batchId(),
                    row.groupName(),
                    row.topicName(),
                    total,
                    accepted,
                    percent,
                    primaryEval != null ? primaryEval.getId() : null,
                    status,
                    row.finalScore(),
                    row.startDate(),
                    row.endDate(),
                    MentorEvaluationService.computeWeightedAverageScore(scoreSource),
                    latestSubmitted != null ? latestSubmitted.getSubmittedAt() : null,
                    primaryEval != null ? primaryEval.getPeriodLabel() : null,
                    matchingEvals.size(),
                    submittedCount,
                    isInternshipOverdue(row.endDate(), status)
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public CandidateEvaluationSummaryDto getCandidateSummary(UUID candidateUserId, String batchId) {
        CandidateSummary profile = profileServiceClient.getCandidateSummary(candidateUserId).orElse(null);

        List<CandidateSkillBadgeDto> skills = jdbcTemplate.query(
                """
                SELECT ss.skill_id, s.name AS skill_name, ss.verified_score, ss.level
                FROM skill_scores ss
                JOIN skills s ON s.id = ss.skill_id
                WHERE ss.user_id = ?
                ORDER BY COALESCE(ss.verified_score, ss.self_score, 0) DESC, s.name ASC
                """,
                (rs, i) -> new CandidateSkillBadgeDto(
                        UUID.fromString(rs.getString("skill_id")),
                        rs.getString("skill_name"),
                        rs.getObject("verified_score") != null ? rs.getShort("verified_score") : null,
                        rs.getString("level")
                ),
                candidateUserId
        );

        List<InternshipTaskRow> allTasks = profileServiceClient.getCandidateInternshipTasks(candidateUserId, null, batchId);

        List<AcceptedInternshipTaskDto> acceptedTasks = allTasks.stream()
                .filter(t -> t.acceptedScore() != null)
                .map(t -> new AcceptedInternshipTaskDto(t.title(), t.acceptedScore(), t.acceptedAt()))
                .toList();

        return new CandidateEvaluationSummaryDto(
                candidateUserId,
                resolveCandidateDisplayName(
                        profile != null ? profile.fullName() : null,
                        profile != null ? profile.email() : null,
                        candidateUserId),
                profile != null ? profile.email() : null,
                null,
                skills,
                acceptedTasks,
                allTasks.size(),
                acceptedTasks.size()
        );
    }

    private List<InternshipRow> loadMentorInternships(String mentorEmail, boolean includeEnded) {
        List<MentorInternshipRow> rows = includeEnded
                ? profileServiceClient.getMentorInternships(mentorEmail, true)
                : profileServiceClient.getMentorInternships(mentorEmail);
        return rows.stream().map(r -> new InternshipRow(
                r.internshipId(),
                r.userId(),
                r.batchId(),
                r.batchName(),
                r.groupName(),
                r.topicName(),
                r.endDate() != null ? r.endDate().toString() : null,
                r.fullName(),
                r.email(),
                (int) r.taskCount(),
                r.acceptedTaskCount() != null
                        ? (int) Math.min(r.taskCount(), Math.max(0L, r.acceptedTaskCount()))
                        : 0,
                r.finalScore(),
                r.startDate() != null ? r.startDate().toString() : null,
                normalizeInternshipStatus(r.status())
        )).toList();
    }

    private List<InternshipRow> loadMentorInternships(String mentorEmail) {
        return loadMentorInternships(mentorEmail, false);
    }

    private static String normalizeInternshipStatus(String rawStatus) {
        if (!StringUtils.hasText(rawStatus)) {
            return "ACTIVE";
        }
        return rawStatus.trim().toUpperCase(Locale.ROOT);
    }

    private String resolveMentorEmail(UUID mentorId, String mentorEmailHint) {
        if (StringUtils.hasText(mentorEmailHint)) {
            return mentorEmailHint.trim();
        }
        String jwtEmail = extractEmailFromSecurityContext();
        if (StringUtils.hasText(jwtEmail)) {
            return jwtEmail.trim();
        }
        if (authClient == null) {
            log.warn("Không thể xác định email mentor cho mentorId={}: thiếu X-User-Email/JWT và AuthClient không khả dụng", mentorId);
            return null;
        }
        String token = internalServiceToken != null ? internalServiceToken.trim() : "";
        try {
            AuthUserDto user = authClient.getUserById(mentorId, token);
            if (user != null && StringUtils.hasText(user.email())) {
                return user.email().trim();
            }
            log.warn("auth-service trả về user không có email cho mentorId={}", mentorId);
            return null;
        } catch (Exception ex) {
            log.warn("Không thể lấy email mentor từ auth-service cho mentorId={}: {}", mentorId, ex.getMessage());
            return null;
        }
    }

    private String extractEmailFromSecurityContext() {
        if (jwtTokenProvider == null) {
            return null;
        }
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getCredentials() instanceof String token && StringUtils.hasText(token)) {
                return jwtTokenProvider.getEmail(token);
            }
        } catch (Exception ex) {
            log.debug("Không thể đọc email từ SecurityContext JWT: {}", ex.getMessage());
        }
        return null;
    }

    private static UUID findDefaultTemplateId(List<EvaluationTemplate> templates, String context) {
        return templates.stream()
                .filter(t -> context.equalsIgnoreCase(t.getContext()))
                .map(EvaluationTemplate::getId)
                .findFirst()
                .orElse(templates.isEmpty() ? null : templates.get(0).getId());
    }

    private static String internKey(UUID userId, String batchId) {
        return userId + "|" + (batchId != null ? batchId.trim() : "");
    }

    private static String resolveCandidateDisplayName(String fullName, String email, UUID userId) {
        if (StringUtils.hasText(fullName)) return fullName.trim();
        if (StringUtils.hasText(email)) return email.trim();
        return "Ứng viên " + userId.toString().substring(0, 8);
    }

    private static String normalizeOptionalContext(String context) {
        if (!StringUtils.hasText(context)) return null;
        String upper = context.trim().toUpperCase(Locale.ROOT);
        if (!Evaluation.CONTEXT_INTERNSHIP.equals(upper) && !Evaluation.CONTEXT_INTERVIEW.equals(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "context không hợp lệ, chỉ chấp nhận INTERNSHIP hoặc INTERVIEW");
        }
        return upper;
    }

    private static OffsetDateTime toOffsetDateTime(Timestamp ts) {
        return ts != null ? ts.toInstant().atOffset(ZoneOffset.UTC) : null;
    }

    private static boolean isInternshipOverdue(String endDate, String status) {
        if ("SUBMITTED".equalsIgnoreCase(status) || !StringUtils.hasText(endDate)) {
            return false;
        }
        try {
            return LocalDate.parse(endDate.trim().substring(0, 10)).isBefore(LocalDate.now());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isDeadlineOverdue(String deadline, String status) {
        if ("SUBMITTED".equalsIgnoreCase(status) || !StringUtils.hasText(deadline)) {
            return false;
        }
        String trimmed = deadline.trim();
        try {
            return OffsetDateTime.parse(trimmed).isBefore(OffsetDateTime.now());
        } catch (Exception ignored) {}
        try {
            return LocalDateTime.parse(trimmed).isBefore(LocalDateTime.now());
        } catch (Exception ignored) {}
        try {
            return LocalDate.parse(trimmed.substring(0, Math.min(10, trimmed.length()))).isBefore(LocalDate.now());
        } catch (Exception ignored) {
            return false;
        }
    }

    private record InternshipRow(
            UUID internshipId,
            UUID userId,
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            String endDate,
            String fullName,
            String email,
            int totalTasks,
            int acceptedTasks,
            BigDecimal finalScore,
            String startDate,
            String internshipStatus
    ) {
        private InternshipRow(
                UUID internshipId,
                UUID userId,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                String endDate,
                String fullName,
                String email,
                int totalTasks,
                int acceptedTasks
        ) {
            this(internshipId, userId, batchId, batchName, groupName, topicName,
                    endDate, fullName, email, totalTasks, acceptedTasks, null, null, "ACTIVE");
        }

        private InternshipRow(
                UUID internshipId,
                UUID userId,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                String endDate,
                String fullName,
                String email,
                int totalTasks,
                int acceptedTasks,
                BigDecimal finalScore
        ) {
            this(internshipId, userId, batchId, batchName, groupName, topicName,
                    endDate, fullName, email, totalTasks, acceptedTasks, finalScore, null, "ACTIVE");
        }
    }

    private record TaskRow(String title, BigDecimal acceptedScore, OffsetDateTime acceptedAt) {}
}
