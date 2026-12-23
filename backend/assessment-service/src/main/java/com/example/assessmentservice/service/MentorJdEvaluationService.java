package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.client.JobInternalClient;
import com.example.assessmentservice.client.JobInternalClient.CandidateJobSummaryRow;
import com.example.assessmentservice.client.JobInternalClient.JobSkillItem;
import com.example.assessmentservice.client.JobInternalClient.JobSkillsDetailRow;
import com.example.assessmentservice.client.JobInternalClient.MentorEnrolledCandidateRow;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateInternshipDetailRow;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.client.ProfileServiceClient.InternshipTaskRow;
import com.example.assessmentservice.client.ProfileServiceClient.MentorAssignedCandidateRow;
import com.example.assessmentservice.client.RecruitmentInternalClient;
import com.example.assessmentservice.client.RecruitmentInternalClient.CandidatePlacementSummary;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.dto.MentorEvaluationDto.EvaluationDetailResponse;
import com.example.assessmentservice.dto.MentorJdEvaluationDtos.*;
import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.EvaluationJdSkillScore;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.repository.EvaluationJdSkillScoreRepository;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.SkillRepository;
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
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MentorJdEvaluationService {

    private final ProfileServiceClient profileServiceClient;
    private final JobInternalClient jobInternalClient;
    private final RecruitmentInternalClient recruitmentInternalClient;
    private final EvaluationRepository evaluationRepository;
    private final EvaluationJdSkillScoreRepository jdSkillScoreRepository;
    private final SkillRepository skillRepository;
    private final CanonicalSkillResolver skillResolver;
    private final MentorEvaluationService mentorEvaluationService;
    private final JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private AuthClient authClient;

    @Autowired(required = false)
    private JwtTokenProvider jwtTokenProvider;

    @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:local-internal-token}}")
    private String internalServiceToken;

    public MentorJdEvaluationService(
            ProfileServiceClient profileServiceClient,
            JobInternalClient jobInternalClient,
            RecruitmentInternalClient recruitmentInternalClient,
            EvaluationRepository evaluationRepository,
            EvaluationJdSkillScoreRepository jdSkillScoreRepository,
            SkillRepository skillRepository,
            CanonicalSkillResolver skillResolver,
            MentorEvaluationService mentorEvaluationService,
            JdbcTemplate jdbcTemplate) {
        this.profileServiceClient = profileServiceClient;
        this.jobInternalClient = jobInternalClient;
        this.recruitmentInternalClient = recruitmentInternalClient;
        this.evaluationRepository = evaluationRepository;
        this.jdSkillScoreRepository = jdSkillScoreRepository;
        this.skillRepository = skillRepository;
        this.skillResolver = skillResolver;
        this.mentorEvaluationService = mentorEvaluationService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public MentorAssignedJdsResponse getAssignedJds(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            String batchIdFilter,
            String keyword) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        Map<UUID, AssignedCandidateAccumulator> accMap = collectAssignedCandidates(mentorId, mentorEmail);
        if (accMap.isEmpty()) {
            return new MentorAssignedJdsResponse(List.of(), List.of());
        }

        List<Evaluation> mentorEvals = evaluationRepository.findDetailedByMentorId(mentorId);
        Map<UUID, Map<UUID, List<Evaluation>>> evalsByJobAndUser = new HashMap<>();
        for (Evaluation eval : mentorEvals) {
            if (eval.getJobId() != null && eval.getUserId() != null) {
                evalsByJobAndUser
                        .computeIfAbsent(eval.getJobId(), k -> new HashMap<>())
                        .computeIfAbsent(eval.getUserId(), k -> new ArrayList<>())
                        .add(eval);
            }
        }

        String normRole = requesterRole != null ? requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "") : "";
        boolean isPrivileged = "STAFF".equals(normRole) || "ADMIN".equals(normRole);

        Map<UUID, AssignedJdAccumulator> jdMap = new LinkedHashMap<>();
        Map<String, AssignedBatchAccumulator> batchMap = new LinkedHashMap<>();
        Map<UUID, Optional<JobSkillsDetailRow>> privateJobDetailCache = new HashMap<>();

        for (AssignedCandidateAccumulator acc : accMap.values()) {
            List<CandidateInternshipDetailRow> internships = profileServiceClient.getCandidateInternships(acc.userId);
            List<CandidatePlacementSummary> placements = recruitmentInternalClient.getCandidatePlacements(acc.userId);

            Set<UUID> extraJobIds = new LinkedHashSet<>(acc.jobIds);
            Map<UUID, CandidateInternshipDetailRow> internshipByJobId = new HashMap<>();
            Map<String, CandidateInternshipDetailRow> internshipByBatchId = new HashMap<>();
            for (CandidateInternshipDetailRow row : internships) {
                if (row.jobId() != null) {
                    extraJobIds.add(row.jobId());
                    internshipByJobId.putIfAbsent(row.jobId(), row);
                }
                if (StringUtils.hasText(row.batchId())) {
                    internshipByBatchId.putIfAbsent(row.batchId().trim(), row);
                }
            }
            Map<UUID, CandidatePlacementSummary> placementByJobId = new HashMap<>();
            for (CandidatePlacementSummary p : placements) {
                if (p.jobId() != null) {
                    extraJobIds.add(p.jobId());
                    placementByJobId.putIfAbsent(p.jobId(), p);
                }
            }

            List<CandidateJobSummaryRow> candidateJds = jobInternalClient.getCandidateJds(acc.userId, extraJobIds);
            for (CandidateJobSummaryRow jd : candidateJds) {
                if (jd == null || jd.jobId() == null) continue;
                boolean assignedToMe = isAssignedMentorForJob(
                        mentorId, mentorEmail, jd.assignedMentorId(), jd.assignedMentorEmail());
                if (!isPrivileged && "PRIVATE".equalsIgnoreCase(jd.visibility()) && !assignedToMe) {
                    JobSkillsDetailRow jdDetail = privateJobDetailCache
                            .computeIfAbsent(jd.jobId(), jid -> jobInternalClient.getJobSkillsDetail(jid))
                            .orElse(null);
                    boolean enrolledInPrivateJd = jdDetail != null
                            && jdDetail.enrolledCandidateIds() != null
                            && jdDetail.enrolledCandidateIds().contains(acc.userId);
                    if (!enrolledInPrivateJd) {
                        continue;
                    }
                }
                CandidatePlacementSummary placement = placementByJobId.get(jd.jobId());
                String resolvedBatchId = firstNonBlank(
                        jd.iocBatchId(),
                        placement != null ? placement.batchId() : null
                );
                CandidateInternshipDetailRow intern = internshipByJobId.get(jd.jobId());
                if (intern == null && StringUtils.hasText(resolvedBatchId)) {
                    intern = internshipByBatchId.get(resolvedBatchId);
                }
                if (intern == null && !internships.isEmpty()) {
                    intern = internships.get(0);
                }
                final String finalBatchId = !StringUtils.hasText(resolvedBatchId) && intern != null
                        ? intern.batchId()
                        : resolvedBatchId;
                final String finalBatchName = firstNonBlank(
                        jd.iocBatchName(),
                        intern != null ? intern.batchName() : null,
                        finalBatchId
                );

                AssignedJdAccumulator jdAcc = jdMap.computeIfAbsent(jd.jobId(), k -> new AssignedJdAccumulator(
                        jd.jobId(),
                        jd.title(),
                        jd.position(),
                        jd.companyId(),
                        jd.companyName(),
                        jd.visibility(),
                        finalBatchId,
                        finalBatchName,
                        assignedToMe,
                        jd.skillCount()
                ));
                jdAcc.assignedToCurrentMentor = jdAcc.assignedToCurrentMentor || assignedToMe;
                jdAcc.candidateIds.add(acc.userId);
                if (StringUtils.hasText(finalBatchId)) {
                    if (!StringUtils.hasText(jdAcc.iocBatchId)) {
                        jdAcc.iocBatchId = finalBatchId;
                        jdAcc.iocBatchName = finalBatchName;
                    }
                    jdAcc.batchIds.add(finalBatchId);
                    AssignedBatchAccumulator batchAcc = batchMap.computeIfAbsent(
                            finalBatchId,
                            k -> new AssignedBatchAccumulator(finalBatchId, finalBatchName));
                    batchAcc.jobIds.add(jd.jobId());
                    batchAcc.candidateIds.add(acc.userId);
                }
                for (String b : acc.batchIds) {
                    if (!StringUtils.hasText(b)) continue;
                    jdAcc.batchIds.add(b.trim());
                }
            }
        }

        List<MentorAssignedBatchOptionDto> batches = batchMap.values().stream()
                .map(b -> new MentorAssignedBatchOptionDto(
                        b.batchId,
                        StringUtils.hasText(b.batchName) ? b.batchName : b.batchId,
                        b.jobIds.size(),
                        b.candidateIds.size()))
                .sorted(Comparator.comparing(MentorAssignedBatchOptionDto::batchName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        String bFilter = StringUtils.hasText(batchIdFilter) ? batchIdFilter.trim() : "";
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        List<MentorAssignedJdOptionDto> jds = new ArrayList<>();
        for (AssignedJdAccumulator jd : jdMap.values()) {
            if (StringUtils.hasText(bFilter)) {
                boolean matchesBatch = bFilter.equalsIgnoreCase(jd.iocBatchId)
                        || jd.batchIds.stream().anyMatch(b -> bFilter.equalsIgnoreCase(b));
                if (!matchesBatch) continue;
            }
            if (StringUtils.hasText(kw)) {
                boolean matched = (jd.jobTitle != null && jd.jobTitle.toLowerCase(Locale.ROOT).contains(kw))
                        || (jd.position != null && jd.position.toLowerCase(Locale.ROOT).contains(kw))
                        || (jd.companyName != null && jd.companyName.toLowerCase(Locale.ROOT).contains(kw))
                        || (jd.iocBatchName != null && jd.iocBatchName.toLowerCase(Locale.ROOT).contains(kw))
                        || (jd.iocBatchId != null && jd.iocBatchId.toLowerCase(Locale.ROOT).contains(kw));
                if (!matched) continue;
            }

            Map<UUID, List<Evaluation>> jobUserEvals = evalsByJobAndUser.getOrDefault(jd.jobId, Map.of());
            int submittedCount = 0;
            for (UUID uid : jd.candidateIds) {
                boolean hasSubmitted = jobUserEvals.getOrDefault(uid, List.of()).stream()
                        .anyMatch(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()));
                if (hasSubmitted) submittedCount++;
            }
            int candidateCount = jd.candidateIds.size();
            int pendingCount = Math.max(0, candidateCount - submittedCount);

            jds.add(new MentorAssignedJdOptionDto(
                    jd.jobId,
                    jd.jobTitle,
                    jd.position,
                    jd.companyId,
                    jd.companyName,
                    jd.visibility,
                    jd.iocBatchId,
                    jd.iocBatchName,
                    jd.assignedToCurrentMentor,
                    jd.jdSkillCount,
                    candidateCount,
                    pendingCount,
                    submittedCount
            ));
        }

        jds.sort(Comparator
                .comparing(MentorAssignedJdOptionDto::assignedToCurrentMentor).reversed()
                .thenComparing(o -> "PRIVATE".equalsIgnoreCase(o.visibility()) ? 0 : 1)
                .thenComparing(MentorAssignedJdOptionDto::jobTitle, Comparator.nullsLast(String::compareToIgnoreCase)));

        return new MentorAssignedJdsResponse(batches, jds);
    }

    @Transactional(readOnly = true)
    public List<JdAssignedCandidateItemDto> getAssignedCandidatesForJd(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID jobId,
            String batchIdFilter,
            String keyword) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn JD cần đánh giá");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        String normRole = requesterRole != null ? requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "") : "";
        boolean isPrivileged = "STAFF".equals(normRole) || "ADMIN".equals(normRole);

        JobSkillsDetailRow jobDetail = jobInternalClient.getJobSkillsDetail(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        Map<UUID, AssignedCandidateAccumulator> accMap = collectAssignedCandidates(mentorId, mentorEmail);
        boolean isAssignedMentorForJd = mentorId.equals(jobDetail.assignedMentorId())
                || (StringUtils.hasText(mentorEmail)
                        && StringUtils.hasText(jobDetail.assignedMentorEmail())
                        && mentorEmail.equalsIgnoreCase(jobDetail.assignedMentorEmail().trim()));

        List<Evaluation> mentorEvalsForJob = evaluationRepository.findDetailedByMentorId(mentorId).stream()
                .filter(e -> jobId.equals(e.getJobId()) && e.getUserId() != null)
                .toList();
        List<UUID> evalIds = mentorEvalsForJob.stream().map(Evaluation::getId).toList();
        Map<UUID, List<EvaluationJdSkillScore>> jdScoresByEval = evalIds.isEmpty()
                ? Map.of()
                : jdSkillScoreRepository.findDetailedByEvaluationIdIn(evalIds).stream()
                        .collect(Collectors.groupingBy(s -> s.getEvaluation().getId()));
        Map<UUID, List<Evaluation>> evalsByUser = mentorEvalsForJob.stream()
                .collect(Collectors.groupingBy(Evaluation::getUserId));

        String bFilter = StringUtils.hasText(batchIdFilter) ? batchIdFilter.trim() : "";
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        List<JdAssignedCandidateItemDto> items = new ArrayList<>();
        boolean foundAnyAuthorizedCandidate = false;

        for (AssignedCandidateAccumulator acc : accMap.values()) {
            List<CandidateInternshipDetailRow> internships = profileServiceClient.getCandidateInternships(acc.userId);
            List<CandidatePlacementSummary> placements = recruitmentInternalClient.getCandidatePlacements(acc.userId);

            boolean belongsToJob = (jobDetail.enrolledCandidateIds() != null && jobDetail.enrolledCandidateIds().contains(acc.userId))
                    || acc.jobIds.contains(jobId);

            CandidateInternshipDetailRow matchedInternship = null;
            Set<UUID> extraJobIds = new LinkedHashSet<>(acc.jobIds);
            Set<String> candidateBatches = new LinkedHashSet<>(acc.batchIds);
            for (CandidateInternshipDetailRow row : internships) {
                if (row.batchId() != null) candidateBatches.add(row.batchId().trim());
                if (row.jobId() != null) extraJobIds.add(row.jobId());
                if (jobId.equals(row.jobId())
                        || (StringUtils.hasText(jobDetail.iocBatchId())
                                && StringUtils.hasText(row.batchId())
                                && jobDetail.iocBatchId().trim().equalsIgnoreCase(row.batchId().trim()))) {
                    belongsToJob = true;
                    if (matchedInternship == null) matchedInternship = row;
                }
            }
            if (matchedInternship == null && !internships.isEmpty()) {
                matchedInternship = internships.get(0);
            }
            for (CandidatePlacementSummary placement : placements) {
                if (placement.jobId() != null) extraJobIds.add(placement.jobId());
                if (jobId.equals(placement.jobId())) {
                    belongsToJob = true;
                }
                if (StringUtils.hasText(placement.batchId())) {
                    candidateBatches.add(placement.batchId().trim());
                }
            }
            if (!belongsToJob) {
                List<CandidateJobSummaryRow> candidateJds = jobInternalClient.getCandidateJds(acc.userId, extraJobIds);
                belongsToJob = candidateJds.stream().anyMatch(j -> jobId.equals(j.jobId()));
            }
            if (!belongsToJob) {
                continue;
            }
            if (!canAccessCandidateOnJob(
                    mentorId,
                    mentorEmail,
                    isPrivileged,
                    jobDetail.visibility(),
                    jobDetail.assignedMentorId(),
                    jobDetail.assignedMentorEmail(),
                    jobDetail.enrolledCandidateIds(),
                    acc.userId)) {
                continue;
            }
            foundAnyAuthorizedCandidate = true;

            if (StringUtils.hasText(jobDetail.iocBatchId())) {
                candidateBatches.add(jobDetail.iocBatchId().trim());
            }
            if (StringUtils.hasText(bFilter)
                    && candidateBatches.stream().noneMatch(b -> bFilter.equalsIgnoreCase(b))) {
                continue;
            }

            String displayName = StringUtils.hasText(acc.fullName)
                    ? acc.fullName
                    : (StringUtils.hasText(acc.email) ? acc.email : acc.userId.toString());
            if (StringUtils.hasText(kw)) {
                boolean matched = displayName.toLowerCase(Locale.ROOT).contains(kw)
                        || (acc.email != null && acc.email.toLowerCase(Locale.ROOT).contains(kw))
                        || (acc.classCode != null && acc.classCode.toLowerCase(Locale.ROOT).contains(kw));
                if (!matched) continue;
            }

            List<Evaluation> userJobEvals = evalsByUser.getOrDefault(acc.userId, List.of());
            Evaluation primaryEval = userJobEvals.stream()
                    .filter(e -> Evaluation.STATUS_DRAFT.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(userJobEvals.isEmpty() ? null : userJobEvals.get(0));
            Evaluation latestSubmitted = userJobEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(null);
            int submittedCount = (int) userJobEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .count();
            Evaluation avgSource = latestSubmitted != null ? latestSubmitted : primaryEval;
            Double avgScore = avgSource != null
                    ? MentorEvaluationService.computeWeightedAverageScore(avgSource, jdScoresByEval.getOrDefault(avgSource.getId(), List.of()))
                    : null;

            items.add(new JdAssignedCandidateItemDto(
                    acc.userId,
                    displayName,
                    acc.email,
                    acc.classCode,
                    new ArrayList<>(candidateBatches),
                    matchedInternship != null ? matchedInternship.taskCount() : 0L,
                    matchedInternship != null ? matchedInternship.finalScore() : null,
                    primaryEval != null ? primaryEval.getId() : null,
                    primaryEval != null ? primaryEval.getStatus() : "PENDING",
                    submittedCount,
                    avgScore
            ));
        }

        if (!isPrivileged && !isAssignedMentorForJd && !foundAnyAuthorizedCandidate) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập danh sách ứng viên của JD này");
        }

        items.sort(Comparator.comparing(JdAssignedCandidateItemDto::fullName, Comparator.nullsLast(String::compareToIgnoreCase)));
        return items;
    }

    @Transactional(readOnly = true)
    public List<AssignedCandidateItemDto> getAssignedCandidates(
            UUID mentorId,
            String mentorEmailHint,
            String keyword,
            String batchIdFilter) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        Map<UUID, AssignedCandidateAccumulator> accMap = collectAssignedCandidates(mentorId, mentorEmail);

        if (accMap.isEmpty()) {
            return List.of();
        }

        // Fill missing profile names/emails via batch call
        Set<UUID> missingProfileIds = accMap.values().stream()
                .filter(a -> !StringUtils.hasText(a.fullName) || !StringUtils.hasText(a.email))
                .map(a -> a.userId)
                .collect(Collectors.toSet());
        if (!missingProfileIds.isEmpty()) {
            Map<UUID, CandidateSummary> summaries = profileServiceClient.getCandidateSummaries(missingProfileIds);
            for (UUID uid : missingProfileIds) {
                CandidateSummary s = summaries.get(uid);
                if (s != null) {
                    AssignedCandidateAccumulator a = accMap.get(uid);
                    if (!StringUtils.hasText(a.fullName) && StringUtils.hasText(s.fullName())) a.fullName = s.fullName();
                    if (!StringUtils.hasText(a.email) && StringUtils.hasText(s.email())) a.email = s.email();
                    if (!StringUtils.hasText(a.classCode) && StringUtils.hasText(s.classCode())) a.classCode = s.classCode();
                }
            }
        }

        List<Evaluation> mentorEvals = evaluationRepository.findDetailedByMentorId(mentorId);
        Map<UUID, List<Evaluation>> evalsByUser = mentorEvals.stream()
                .filter(e -> e.getUserId() != null)
                .collect(Collectors.groupingBy(Evaluation::getUserId));

        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        String bFilter = StringUtils.hasText(batchIdFilter) ? batchIdFilter.trim() : "";

        List<AssignedCandidateItemDto> result = new ArrayList<>();
        for (AssignedCandidateAccumulator acc : accMap.values()) {
            if (StringUtils.hasText(bFilter) && !acc.batchIds.contains(bFilter)) {
                continue;
            }
            String displayName = StringUtils.hasText(acc.fullName)
                    ? acc.fullName
                    : (StringUtils.hasText(acc.email) ? acc.email : acc.userId.toString());
            if (StringUtils.hasText(kw)) {
                boolean matched = displayName.toLowerCase(Locale.ROOT).contains(kw)
                        || (acc.email != null && acc.email.toLowerCase(Locale.ROOT).contains(kw))
                        || (acc.classCode != null && acc.classCode.toLowerCase(Locale.ROOT).contains(kw));
                if (!matched) continue;
            }

            List<Evaluation> userEvals = evalsByUser.getOrDefault(acc.userId, List.of());
            int submittedCount = (int) userEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .count();
            int submittedDistinctJobs = (int) userEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()) && e.getJobId() != null)
                    .map(Evaluation::getJobId)
                    .distinct()
                    .count();
            int jdCount = acc.jobIds.size();
            int pendingCount = jdCount > 0
                    ? Math.max(0, jdCount - submittedDistinctJobs)
                    : Math.max(0, acc.batchIds.size() - submittedCount);

            result.add(new AssignedCandidateItemDto(
                    acc.userId,
                    displayName,
                    acc.email,
                    acc.classCode,
                    new ArrayList<>(acc.batchIds),
                    jdCount,
                    acc.batchIds.size(),
                    pendingCount,
                    submittedCount
            ));
        }

        result.sort(Comparator.comparing(AssignedCandidateItemDto::fullName, Comparator.nullsLast(String::compareToIgnoreCase)));
        return result;
    }

    @Transactional(readOnly = true)
    public List<CandidateJobEvaluationOptionDto> getCandidateJdsForMentor(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID candidateUserId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        enforceMentorAssignmentAccess(mentorId, mentorEmail, requesterRole, candidateUserId);

        List<CandidateInternshipDetailRow> internships = profileServiceClient.getCandidateInternships(candidateUserId);
        List<CandidatePlacementSummary> placements = recruitmentInternalClient.getCandidatePlacements(candidateUserId);

        Set<UUID> extraJobIds = new LinkedHashSet<>();
        Map<UUID, CandidateInternshipDetailRow> internshipByJobId = new HashMap<>();
        Map<String, CandidateInternshipDetailRow> internshipByBatchId = new HashMap<>();
        for (CandidateInternshipDetailRow row : internships) {
            if (row.jobId() != null) {
                extraJobIds.add(row.jobId());
                internshipByJobId.putIfAbsent(row.jobId(), row);
            }
            if (StringUtils.hasText(row.batchId())) {
                internshipByBatchId.putIfAbsent(row.batchId().trim(), row);
            }
        }
        Map<UUID, CandidatePlacementSummary> placementByJobId = new HashMap<>();
        for (CandidatePlacementSummary p : placements) {
            if (p.jobId() != null) {
                extraJobIds.add(p.jobId());
                placementByJobId.putIfAbsent(p.jobId(), p);
            }
        }

        List<CandidateJobSummaryRow> candidateJds = jobInternalClient.getCandidateJds(candidateUserId, extraJobIds);
        List<Evaluation> mentorUserEvals = evaluationRepository.findDetailedByMentorId(mentorId).stream()
                .filter(e -> candidateUserId.equals(e.getUserId()))
                .toList();
        List<UUID> evalIds = mentorUserEvals.stream().map(Evaluation::getId).toList();
        Map<UUID, List<EvaluationJdSkillScore>> jdScoresByEval = evalIds.isEmpty()
                ? Map.of()
                : jdSkillScoreRepository.findDetailedByEvaluationIdIn(evalIds).stream()
                        .collect(Collectors.groupingBy(s -> s.getEvaluation().getId()));

        List<CandidateJobEvaluationOptionDto> options = new ArrayList<>();
        for (CandidateJobSummaryRow jd : candidateJds) {
            CandidatePlacementSummary placement = placementByJobId.get(jd.jobId());
            String resolvedBatchId = firstNonBlank(
                    jd.iocBatchId(),
                    placement != null ? placement.batchId() : null
            );
            CandidateInternshipDetailRow intern = internshipByJobId.get(jd.jobId());
            if (intern == null && StringUtils.hasText(resolvedBatchId)) {
                intern = internshipByBatchId.get(resolvedBatchId);
            }
            if (intern == null && !internships.isEmpty()) {
                intern = internships.get(0);
            }
            if (!StringUtils.hasText(resolvedBatchId) && intern != null) {
                resolvedBatchId = intern.batchId();
            }

            List<Evaluation> jobEvals = mentorUserEvals.stream()
                    .filter(e -> jd.jobId().equals(e.getJobId()))
                    .toList();
            Evaluation primaryEval = jobEvals.stream()
                    .filter(e -> Evaluation.STATUS_DRAFT.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(jobEvals.isEmpty() ? null : jobEvals.get(0));
            Evaluation latestSubmitted = jobEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .findFirst()
                    .orElse(null);
            int submittedCount = (int) jobEvals.stream()
                    .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.getStatus()))
                    .count();
            Evaluation avgSource = latestSubmitted != null ? latestSubmitted : primaryEval;
            Double avgScore = avgSource != null
                    ? MentorEvaluationService.computeWeightedAverageScore(avgSource, jdScoresByEval.getOrDefault(avgSource.getId(), List.of()))
                    : null;

            boolean assignedToMe = mentorId.equals(jd.assignedMentorId())
                    || (StringUtils.hasText(mentorEmail) && StringUtils.hasText(jd.assignedMentorEmail())
                    && mentorEmail.equalsIgnoreCase(jd.assignedMentorEmail().trim()));

            options.add(new CandidateJobEvaluationOptionDto(
                    jd.jobId(),
                    jd.title(),
                    jd.position(),
                    jd.companyId(),
                    jd.companyName(),
                    jd.visibility(),
                    jd.assignedMentorId(),
                    assignedToMe,
                    resolvedBatchId,
                    firstNonBlank(jd.iocBatchName(), intern != null ? intern.batchName() : null, resolvedBatchId),
                    intern != null ? intern.groupName() : null,
                    intern != null ? intern.topicName() : jd.title(),
                    intern != null ? intern.taskCount() : 0L,
                    intern != null ? intern.finalScore() : null,
                    jd.skillCount(),
                    primaryEval != null ? primaryEval.getId() : null,
                    primaryEval != null ? primaryEval.getStatus() : "PENDING",
                    submittedCount,
                    avgScore
            ));
        }

        // Prioritize Private JDs assigned to current mentor first
        options.sort(Comparator
                .comparing(CandidateJobEvaluationOptionDto::assignedToCurrentMentor).reversed()
                .thenComparing(o -> "PRIVATE".equalsIgnoreCase(o.visibility()) ? 0 : 1)
                .thenComparing(CandidateJobEvaluationOptionDto::jobTitle, Comparator.nullsLast(String::compareToIgnoreCase)));
        return options;
    }

    @Transactional(readOnly = true)
    public JdEvaluationContextResponse getJdEvaluationContext(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID jobId,
            UUID candidateUserId,
            String requestedBatchId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (candidateUserId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ứng viên trước");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        enforceMentorAssignmentAccess(mentorId, mentorEmail, requesterRole, candidateUserId);

        JobSkillsDetailRow jobDetail = jobInternalClient.getJobSkillsDetail(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        enforceCandidateJobAccess(mentorId, mentorEmail, requesterRole, candidateUserId, jobId, jobDetail);

        CandidateSummary profile = profileServiceClient.getCandidateSummary(candidateUserId).orElse(null);
        CandidateBasicDto candidateDto = new CandidateBasicDto(
                candidateUserId,
                profile != null && StringUtils.hasText(profile.fullName()) ? profile.fullName()
                        : (profile != null && StringUtils.hasText(profile.email()) ? profile.email() : candidateUserId.toString()),
                profile != null ? profile.email() : null,
                profile != null ? profile.classCode() : null
        );

        final String initialBatchId = firstNonBlank(requestedBatchId, jobDetail.iocBatchId());
        List<CandidateInternshipDetailRow> internships = profileServiceClient.getCandidateInternships(candidateUserId);
        CandidateInternshipDetailRow matchedIntern = internships.stream()
                .filter(i -> jobId.equals(i.jobId()))
                .findFirst()
                .orElseGet(() -> StringUtils.hasText(initialBatchId)
                        ? internships.stream().filter(i -> initialBatchId.equals(i.batchId())).findFirst().orElse(null)
                        : (internships.isEmpty() ? null : internships.get(0)));

        String effectiveBatchId = StringUtils.hasText(initialBatchId)
                ? initialBatchId
                : (matchedIntern != null ? matchedIntern.batchId() : null);

        List<InternshipTaskRow> taskRows = profileServiceClient.getCandidateInternshipTasks(
                candidateUserId, null, effectiveBatchId);
        IocInternshipSummaryDto iocSummary = matchedIntern != null
                ? new IocInternshipSummaryDto(
                        matchedIntern.batchId(),
                        firstNonBlank(matchedIntern.batchName(), jobDetail.iocBatchName(), matchedIntern.batchId()),
                        matchedIntern.groupName(),
                        matchedIntern.topicName(),
                        matchedIntern.startDate(),
                        matchedIntern.endDate(),
                        matchedIntern.finalScore(),
                        matchedIntern.taskCount(),
                        matchedIntern.avgTaskScore(),
                        taskRows.stream()
                                .map(t -> new IocTaskItemDto(t.taskId(), t.title(), t.acceptedScore(), t.acceptedAt(), t.batchName()))
                                .toList())
                : (StringUtils.hasText(effectiveBatchId)
                        ? new IocInternshipSummaryDto(
                                effectiveBatchId,
                                firstNonBlank(jobDetail.iocBatchName(), effectiveBatchId),
                                null,
                                jobDetail.title(),
                                null, null, null,
                                taskRows.size(), null,
                                taskRows.stream()
                                        .map(t -> new IocTaskItemDto(t.taskId(), t.title(), t.acceptedScore(), t.acceptedAt(), t.batchName()))
                                        .toList())
                        : null);

        // Load candidate's current skill scores
        Map<UUID, CandidateSkillScoreRow> currentScoresBySkillId = loadCandidateSkillScores(candidateUserId);
        List<Skill> catalog = skillRepository.findAll();

        List<JdSkillEvaluationItemDto> jdSkillItems = new ArrayList<>();
        List<JobSkillItem> rawSkills = jobDetail.skills() != null ? jobDetail.skills() : List.of();
        for (JobSkillItem item : rawSkills) {
            Optional<Skill> mapped = skillResolver.resolveFromCatalog(catalog, item.skillId(), item.skillCode(), item.skillName());
            UUID catalogSkillId = mapped.map(Skill::getId).orElse(null);
            CandidateSkillScoreRow scoreRow = catalogSkillId != null ? currentScoresBySkillId.get(catalogSkillId) : null;
            String ref = firstNonBlank(item.skillId(), item.skillCode(), item.skillName());
            jdSkillItems.add(new JdSkillEvaluationItemDto(
                    ref,
                    catalogSkillId,
                    firstNonBlank(mapped.map(Skill::getCode).orElse(null), item.skillCode(), item.skillId()),
                    firstNonBlank(item.skillName(), mapped.map(Skill::getName).orElse(null), ref),
                    item.required(),
                    item.minScore(),
                    catalogSkillId != null,
                    scoreRow != null ? scoreRow.verifiedScore() : null,
                    scoreRow != null ? scoreRow.level() : null
            ));
        }

        // Load existing evaluations for this (mentorId, candidateUserId, jobId)
        List<EvaluationDetailResponse> allForPair = mentorEvaluationService
                .getMentorStudentEvaluations(mentorId, candidateUserId).stream()
                .filter(e -> jobId.equals(e.jobId()))
                .toList();

        EvaluationDetailResponse existingDraft = allForPair.stream()
                .filter(e -> Evaluation.STATUS_DRAFT.equalsIgnoreCase(e.status()))
                .findFirst()
                .orElse(null);
        List<EvaluationDetailResponse> submittedList = allForPair.stream()
                .filter(e -> Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(e.status()))
                .toList();

        JdInfoDto jdInfo = new JdInfoDto(
                jobDetail.jobId(),
                jobDetail.title(),
                jobDetail.position(),
                jobDetail.companyId(),
                jobDetail.companyName(),
                jobDetail.visibility(),
                effectiveBatchId,
                firstNonBlank(jobDetail.iocBatchName(), matchedIntern != null ? matchedIntern.batchName() : null, effectiveBatchId),
                jobDetail.assignedMentorId(),
                jobDetail.assignedMentorName()
        );

        return new JdEvaluationContextResponse(
                jdInfo,
                candidateDto,
                iocSummary,
                jdSkillItems,
                existingDraft,
                submittedList
        );
    }

    public void enforceMentorAssignmentAccess(UUID mentorId, String mentorEmailHint, String requesterRole, UUID candidateUserId) {
        String normRole = requesterRole != null ? requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "") : "";
        if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
            return;
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        Map<UUID, AssignedCandidateAccumulator> assigned = collectAssignedCandidates(mentorId, mentorEmail);
        if (!assigned.containsKey(candidateUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được phân công đánh giá ứng viên này");
        }
    }

    public void enforceMentorCanEvaluateTemplate(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID candidateUserId,
            String context,
            UUID interviewRoundId) {
        String normRole = requesterRole != null ? requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "") : "";
        if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
            return;
        }
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (candidateUserId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu thông tin ứng viên cần đánh giá");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        if (Evaluation.CONTEXT_INTERVIEW.equalsIgnoreCase(context)) {
            List<RecruitmentInternalClient.MentorInterviewRoundItem> rounds =
                    recruitmentInternalClient.getMentorInterviewRounds(mentorEmail);
            boolean matched = rounds.stream().anyMatch(r ->
                    candidateUserId.equals(r.candidateUserId())
                            && (interviewRoundId == null || interviewRoundId.equals(r.interviewRoundId())));
            if (!matched) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Bạn không được phân công phỏng vấn ứng viên hoặc vòng phỏng vấn này");
            }
            return;
        }
        Map<UUID, AssignedCandidateAccumulator> assigned = collectAssignedCandidates(mentorId, mentorEmail);
        if (!assigned.containsKey(candidateUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được phân công đánh giá ứng viên này");
        }
    }

    public boolean canMentorReadCandidateEvaluations(UUID mentorId, String mentorEmailHint, UUID candidateUserId) {
        if (mentorId == null || candidateUserId == null) {
            return false;
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        Map<UUID, AssignedCandidateAccumulator> assigned = collectAssignedCandidates(mentorId, mentorEmail);
        if (assigned.containsKey(candidateUserId)) {
            return true;
        }
        return recruitmentInternalClient.getMentorInterviewRounds(mentorEmail).stream()
                .anyMatch(r -> candidateUserId.equals(r.candidateUserId()));
    }

    public void enforceMentorCanEvaluateCandidateJob(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID candidateUserId,
            UUID jobId,
            JobSkillsDetailRow preloadedJobDetail) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (candidateUserId == null || jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu thông tin ứng viên hoặc JD cần đánh giá");
        }
        String mentorEmail = resolveMentorEmail(mentorId, mentorEmailHint);
        enforceMentorAssignmentAccess(mentorId, mentorEmail, requesterRole, candidateUserId);

        JobSkillsDetailRow jobDetail = preloadedJobDetail != null
                ? preloadedJobDetail
                : jobInternalClient.getJobSkillsDetail(jobId)
                        .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        enforceCandidateJobAccess(mentorId, mentorEmail, requesterRole, candidateUserId, jobId, jobDetail);
    }

    private void enforceCandidateJobAccess(
            UUID mentorId,
            String mentorEmail,
            String requesterRole,
            UUID candidateUserId,
            UUID jobId,
            JobSkillsDetailRow jobDetail) {
        String normRole = requesterRole != null ? requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "") : "";
        if ("STAFF".equals(normRole) || "ADMIN".equals(normRole)) {
            return;
        }

        boolean candidateBelongsToJob = jobDetail.enrolledCandidateIds() != null
                && jobDetail.enrolledCandidateIds().contains(candidateUserId);

        Set<UUID> extraJobIds = new LinkedHashSet<>();
        if (!candidateBelongsToJob) {
            List<CandidateInternshipDetailRow> internships = profileServiceClient.getCandidateInternships(candidateUserId);
            for (CandidateInternshipDetailRow row : internships) {
                if (jobId.equals(row.jobId())) {
                    candidateBelongsToJob = true;
                    break;
                }
                if (row.jobId() != null) {
                    extraJobIds.add(row.jobId());
                }
                if (StringUtils.hasText(jobDetail.iocBatchId())
                        && StringUtils.hasText(row.batchId())
                        && jobDetail.iocBatchId().trim().equalsIgnoreCase(row.batchId().trim())) {
                    candidateBelongsToJob = true;
                    break;
                }
            }
        }

        if (!candidateBelongsToJob) {
            List<CandidatePlacementSummary> placements = recruitmentInternalClient.getCandidatePlacements(candidateUserId);
            for (CandidatePlacementSummary placement : placements) {
                if (jobId.equals(placement.jobId())) {
                    candidateBelongsToJob = true;
                    break;
                }
                if (placement.jobId() != null) {
                    extraJobIds.add(placement.jobId());
                }
            }
        }

        if (!candidateBelongsToJob) {
            List<CandidateJobSummaryRow> candidateJds = jobInternalClient.getCandidateJds(candidateUserId, extraJobIds);
            candidateBelongsToJob = candidateJds.stream().anyMatch(j -> jobId.equals(j.jobId()));
        }

        if (!candidateBelongsToJob) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ứng viên không thuộc tin tuyển dụng này hoặc bạn không có quyền đánh giá JD này");
        }

        if (!canAccessCandidateOnJob(
                mentorId,
                mentorEmail,
                "STAFF".equals(normRole) || "ADMIN".equals(normRole),
                jobDetail.visibility(),
                jobDetail.assignedMentorId(),
                jobDetail.assignedMentorEmail(),
                jobDetail.enrolledCandidateIds(),
                candidateUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập Private JD này");
        }
    }

    private static boolean isAssignedMentorForJob(
            UUID mentorId,
            String mentorEmail,
            UUID assignedMentorId,
            String assignedMentorEmail) {
        if (mentorId != null && mentorId.equals(assignedMentorId)) {
            return true;
        }
        return StringUtils.hasText(mentorEmail)
                && StringUtils.hasText(assignedMentorEmail)
                && mentorEmail.trim().equalsIgnoreCase(assignedMentorEmail.trim());
    }

    private static boolean canAccessCandidateOnJob(
            UUID mentorId,
            String mentorEmail,
            boolean isPrivileged,
            String visibility,
            UUID assignedMentorId,
            String assignedMentorEmail,
            Collection<UUID> enrolledCandidateIds,
            UUID candidateUserId) {
        if (isPrivileged || !"PRIVATE".equalsIgnoreCase(visibility)) {
            return true;
        }
        if (isAssignedMentorForJob(mentorId, mentorEmail, assignedMentorId, assignedMentorEmail)) {
            return true;
        }
        return enrolledCandidateIds != null && enrolledCandidateIds.contains(candidateUserId);
    }

    private Map<UUID, AssignedCandidateAccumulator> collectAssignedCandidates(UUID mentorId, String mentorEmail) {
        Map<UUID, AssignedCandidateAccumulator> accMap = new LinkedHashMap<>();

        // 1. Profile-service (internships + mentor_candidate_assignments)
        for (MentorAssignedCandidateRow row : profileServiceClient.getMentorAssignedCandidates(mentorId, mentorEmail)) {
            if (row.userId() == null) continue;
            AssignedCandidateAccumulator acc = accMap.computeIfAbsent(row.userId(), AssignedCandidateAccumulator::new);
            if (StringUtils.hasText(row.fullName())) acc.fullName = row.fullName();
            if (StringUtils.hasText(row.email())) acc.email = row.email();
            if (StringUtils.hasText(row.classCode())) acc.classCode = row.classCode();
            if (row.batchIds() != null) acc.batchIds.addAll(row.batchIds());
            if (row.jobIds() != null) acc.jobIds.addAll(row.jobIds());
        }

        // 2. Legacy profile-service mentor internships by email (fallback)
        if (StringUtils.hasText(mentorEmail)) {
            for (ProfileServiceClient.MentorInternshipRow row : profileServiceClient.getMentorInternships(mentorEmail)) {
                if (row.userId() == null) continue;
                AssignedCandidateAccumulator acc = accMap.computeIfAbsent(row.userId(), AssignedCandidateAccumulator::new);
                if (!StringUtils.hasText(acc.fullName) && StringUtils.hasText(row.fullName())) acc.fullName = row.fullName();
                if (!StringUtils.hasText(acc.email) && StringUtils.hasText(row.email())) acc.email = row.email();
                if (StringUtils.hasText(row.batchId())) acc.batchIds.add(row.batchId());
            }
        }

        // 3. Job-service enrolled candidates in Private JDs assigned to mentor
        for (MentorEnrolledCandidateRow row : jobInternalClient.getMentorEnrolledCandidates(mentorId, mentorEmail)) {
            if (row.userId() == null) continue;
            AssignedCandidateAccumulator acc = accMap.computeIfAbsent(row.userId(), AssignedCandidateAccumulator::new);
            if (!StringUtils.hasText(acc.fullName) && StringUtils.hasText(row.candidateName())) acc.fullName = row.candidateName();
            if (!StringUtils.hasText(acc.email) && StringUtils.hasText(row.candidateEmail())) acc.email = row.candidateEmail();
            if (row.jobId() != null) acc.jobIds.add(row.jobId());
            if (StringUtils.hasText(row.iocBatchId())) acc.batchIds.add(row.iocBatchId());
        }

        return accMap;
    }

    private record CandidateSkillScoreRow(Short verifiedScore, String level) {}

    private Map<UUID, CandidateSkillScoreRow> loadCandidateSkillScores(UUID candidateUserId) {
        Map<UUID, CandidateSkillScoreRow> map = new HashMap<>();
        try {
            jdbcTemplate.query(
                    "SELECT skill_id, verified_score, level FROM skill_scores WHERE user_id = ?",
                    rs -> {
                        UUID sid = rs.getObject("skill_id", UUID.class);
                        if (sid != null) {
                            Short vs = rs.getObject("verified_score") != null ? rs.getShort("verified_score") : null;
                            map.put(sid, new CandidateSkillScoreRow(vs, rs.getString("level")));
                        }
                    },
                    candidateUserId
            );
        } catch (Exception ex) {
            log.debug("Could not load skill_scores for {}: {}", candidateUserId, ex.getMessage());
        }
        return map;
    }

    private String resolveMentorEmail(UUID mentorId, String mentorEmailHint) {
        if (StringUtils.hasText(mentorEmailHint)) {
            return mentorEmailHint.trim();
        }
        if (jwtTokenProvider != null) {
            try {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getCredentials() instanceof String token && StringUtils.hasText(token)) {
                    String email = jwtTokenProvider.getEmail(token);
                    if (StringUtils.hasText(email)) return email.trim();
                }
            } catch (Exception ignored) {}
        }
        if (authClient != null) {
            try {
                AuthUserDto user = authClient.getUserById(mentorId, internalServiceToken != null ? internalServiceToken.trim() : "");
                if (user != null && StringUtils.hasText(user.email())) {
                    return user.email().trim();
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (StringUtils.hasText(v)) return v.trim();
        }
        return null;
    }

    private static final class AssignedCandidateAccumulator {
        final UUID userId;
        String fullName;
        String email;
        String classCode;
        final Set<String> batchIds = new LinkedHashSet<>();
        final Set<UUID> jobIds = new LinkedHashSet<>();

        AssignedCandidateAccumulator(UUID userId) {
            this.userId = userId;
        }
    }

    private static final class AssignedBatchAccumulator {
        final String batchId;
        String batchName;
        final Set<UUID> jobIds = new LinkedHashSet<>();
        final Set<UUID> candidateIds = new LinkedHashSet<>();

        AssignedBatchAccumulator(String batchId, String batchName) {
            this.batchId = batchId;
            this.batchName = batchName;
        }
    }

    private static final class AssignedJdAccumulator {
        final UUID jobId;
        final String jobTitle;
        final String position;
        final UUID companyId;
        final String companyName;
        final String visibility;
        String iocBatchId;
        String iocBatchName;
        boolean assignedToCurrentMentor;
        final int jdSkillCount;
        final Set<UUID> candidateIds = new LinkedHashSet<>();
        final Set<String> batchIds = new LinkedHashSet<>();

        AssignedJdAccumulator(
                UUID jobId,
                String jobTitle,
                String position,
                UUID companyId,
                String companyName,
                String visibility,
                String iocBatchId,
                String iocBatchName,
                boolean assignedToCurrentMentor,
                int jdSkillCount) {
            this.jobId = jobId;
            this.jobTitle = jobTitle;
            this.position = position;
            this.companyId = companyId;
            this.companyName = companyName;
            this.visibility = visibility;
            this.iocBatchId = iocBatchId;
            this.iocBatchName = iocBatchName;
            this.assignedToCurrentMentor = assignedToCurrentMentor;
            this.jdSkillCount = jdSkillCount;
        }
    }
}
