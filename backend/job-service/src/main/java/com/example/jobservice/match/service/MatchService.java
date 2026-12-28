package com.example.jobservice.match.service;

import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreId;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.*;
import com.example.jobservice.security.UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);
    private static final ThreadLocal<String> LAST_COMPUTE_SOURCE = new ThreadLocal<>();
    private static final int DEFAULT_MAX_RECOMPUTE_PER_REQUEST = 100;
    private static final int IN_CLAUSE_CHUNK_SIZE = 500;
    private static final int MAX_KEYWORD_SCAN_LIMIT = 500;
    private static final int SUMMARY_BATCH_SIZE = 100;
    private static final Comparator<MatchScore> SCORE_DESC_COMPARATOR = Comparator
            .comparing(MatchScore::getScore, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(MatchScore::getUserId, Comparator.nullsLast(Comparator.naturalOrder()));

    public static String consumeLastComputeSource() {
        String source = LAST_COMPUTE_SOURCE.get();
        LAST_COMPUTE_SOURCE.remove();
        return source != null ? source : "unknown";
    }

    public static void clearLastComputeSource() {
        LAST_COMPUTE_SOURCE.remove();
    }

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final MatchScoreRepository matchScoreRepository;
    private final CandidateSkillClient candidateSkillClient;
    private final ObjectMapper objectMapper;
    private JobEnrolledCandidateRepository enrolledCandidateRepository;
    private CompanyRepository companyRepository;
    private JobOwnershipGuard jobOwnershipGuard;
    private int maxRecomputePerRequest = DEFAULT_MAX_RECOMPUTE_PER_REQUEST;

    @Autowired(required = false)
    public void setJobOwnershipGuard(JobOwnershipGuard jobOwnershipGuard) {
        this.jobOwnershipGuard = jobOwnershipGuard;
    }

    @Autowired(required = false)
    public void setEnrolledCandidateRepository(JobEnrolledCandidateRepository enrolledCandidateRepository) {
        this.enrolledCandidateRepository = enrolledCandidateRepository;
    }

    @Autowired(required = false)
    public void setCompanyRepository(CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
    }

    @Value("${app.match.max-recompute-per-request:100}")
    public void setMaxRecomputePerRequest(int maxRecomputePerRequest) {
        this.maxRecomputePerRequest = Math.max(maxRecomputePerRequest, 0);
    }

    public MatchService(
            JobRepository jobRepository,
            JobSkillRepository jobSkillRepository,
            MatchScoreRepository matchScoreRepository,
            CandidateSkillClient candidateSkillClient,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.jobRepository = jobRepository;
        this.jobSkillRepository = jobSkillRepository;
        this.matchScoreRepository = matchScoreRepository;
        this.candidateSkillClient = candidateSkillClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    public MatchResultResponse computeMatchInternal(UUID jobId, UUID candidateUserId) {
        UserPrincipal internalStaff = UserPrincipal.of(
                candidateUserId,
                "internal@system.local",
                "Internal Service",
                "STAFF",
                null);
        return computeMatch(jobId, candidateUserId, internalStaff);
    }

    public MatchResultResponse computeMatch(UUID jobId, UUID candidateUserId, UserPrincipal principal) {
        log.info("Tính toán điểm khớp cho jobId={}, candidateUserId={}, requesterId={}",
                jobId, candidateUserId, principal != null ? principal.getId() : "anonymous");

        // 1. Kiểm tra quyền truy cập JD theo quy tắc sẵn có của JobService.getJob
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        String role = principal != null && principal.getRole() != null ? principal.getRole() : "";
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }

        if ("HR".equalsIgnoreCase(role)) {
            if (principal == null || principal.getCompanyId() == null || !job.getCompanyId().equals(principal.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
            verifyHrCanManagePrivateJob(job, principal);
        } else if ("STAFF".equalsIgnoreCase(role)
                || "ADMIN".equalsIgnoreCase(role)
                || "INTERNAL_SERVICE".equalsIgnoreCase(role)) {
            // STAFF / ADMIN / INTERNAL_SERVICE được xem mọi JD (kể cả PRIVATE / CLOSED để phục vụ review đơn ứng tuyển)
        } else if ("CANDIDATE".equalsIgnoreCase(role)) {
            // CANDIDATE chỉ xem được JD APPROVED, công ty không LOCKED; với PRIVATE phải là chính mình và đang ACTIVE ghi danh
            if (job.getStatus() != JobStatus.APPROVED || isCompanyLocked(job.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
            if (job.getVisibility() == JobVisibility.PRIVATE) {
                boolean isSelf = principal != null && principal.getId() != null && principal.getId().equals(candidateUserId);
                boolean isActiveEnrolled = isSelf
                        && enrolledCandidateRepository != null
                        && enrolledCandidateRepository.existsByJobIdAndUserIdAndStatus(
                                job.getId(), principal.getId(), JobEnrolledCandidate.STATUS_ACTIVE);
                if (!isActiveEnrolled) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
            } else if (principal == null || principal.getId() == null || !principal.getId().equals(candidateUserId)) {
                throw new ForbiddenException("Không có quyền xem điểm khớp của ứng viên khác");
            }
        } else {
            if (job.getVisibility() == JobVisibility.PRIVATE) {
                boolean allowedMentor = "MENTOR".equalsIgnoreCase(role) && principal != null
                        && ((principal.getId() != null && principal.getId().equals(job.getAssignedMentorId()))
                        || (StringUtils.hasText(principal.getEmail()) && StringUtils.hasText(job.getAssignedMentorEmail())
                                && principal.getEmail().trim().equalsIgnoreCase(job.getAssignedMentorEmail().trim())));
                if (!allowedMentor) {
                    throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
                }
            } else if (job.getStatus() != JobStatus.APPROVED || isCompanyLocked(job.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
        }

        // Tối ưu NT-16: Kiểm tra cache match_scores trước nếu không bị stale
        MatchScoreId scoreId = new MatchScoreId(jobId, candidateUserId);
        MatchScore cachedEntity = matchScoreRepository.findById(scoreId).orElse(null);
        if (cachedEntity != null && !cachedEntity.isStale()) {
            LAST_COMPUTE_SOURCE.set("cache");
            log.info("Lấy điểm khớp từ cache match_scores cho jobId={}, candidateUserId={}", jobId, candidateUserId);
            MatchDetailCodec.ParsedDetail detail = MatchDetailCodec.parse(objectMapper, cachedEntity.getDetail());
            return new MatchResultResponse(
                    jobId,
                    candidateUserId,
                    cachedEntity.getScore().doubleValue(),
                    cachedEntity.isBelowMinimum(),
                    detail.met(),
                    detail.missing(),
                    cachedEntity.getComputedAt(),
                    false
            );
        }

        // 2. Lấy danh sách kỹ năng JD và kỹ năng ứng viên
        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(jobId);
        List<CandidateSkillScore> candidateSkills = candidateSkillClient.getSkills(candidateUserId);

        // 3. Tính điểm khớp qua MatchCalculator
        MatchCalculator.MatchResult matchResult = MatchCalculator.computeMatch(jobSkills, candidateSkills);

        // 4. UPSERT match_scores với stale = false
        OffsetDateTime now = OffsetDateTime.now();
        String detailJson = MatchDetailCodec.serialize(objectMapper, matchResult);

        MatchScore entity = cachedEntity;
        if (entity == null) {
            entity = new MatchScore(
                    jobId,
                    candidateUserId,
                    matchResult.score(),
                    matchResult.belowMinimum(),
                    detailJson,
                    false,
                    now
            );
        } else {
            entity.setScore(matchResult.score());
            entity.setBelowMinimum(matchResult.belowMinimum());
            entity.setDetail(detailJson);
            entity.setStale(false);
            entity.setComputedAt(now);
        }
        matchScoreRepository.save(entity);
        LAST_COMPUTE_SOURCE.set("computed");

        return new MatchResultResponse(
                jobId,
                candidateUserId,
                matchResult.score().doubleValue(),
                matchResult.belowMinimum(),
                matchResult.met(),
                matchResult.missing(),
                now,
                false
        );
    }

    /**
     * NT-16 / DN-03: Tìm kiếm và xếp hạng ứng viên theo JD với bộ đệm match_scores và index (job_id, score DESC)
     */
    public PageResult<MatchedCandidateCardResponse> searchMatchedCandidates(
            UUID jobId,
            int page,
            int size,
            String keyword,
            UserPrincipal principal) {

        long startTime = System.currentTimeMillis();
        log.info("Tìm kiếm ứng viên theo JD: jobId={}, page={}, size={}, hasKeyword={}",
                jobId, page, size, StringUtils.hasText(keyword));

        // 1. Kiểm tra quyền truy cập JD
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng"));

        String role = principal != null && principal.getRole() != null ? principal.getRole() : "";
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }

        if ("HR".equalsIgnoreCase(role)) {
            if (principal == null || principal.getCompanyId() == null || !job.getCompanyId().equals(principal.getCompanyId())) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
            verifyHrCanManagePrivateJob(job, principal);
        } else if (!"STAFF".equalsIgnoreCase(role) && !"ADMIN".equalsIgnoreCase(role)) {
            throw new ForbiddenException("Chỉ Nhà tuyển dụng hoặc Cán bộ mới có quyền tìm kiếm ứng viên theo JD");
        }

        // Bắt buộc size <= 50 (NT-16)
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);

        // 2. Lấy danh sách ID ứng viên công khai
        List<UUID> publicUserIds = candidateSkillClient.getPublicCandidateUserIds();
        List<UUID> distinctPublicUserIds = publicUserIds == null
                ? List.of()
                : publicUserIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctPublicUserIds.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, 0L);
        }

        // 3. Tính toán lại cục bộ cho các dòng stale hoặc ứng viên mới (có trần an toàn mỗi request)
        Set<UUID> freshUserIds = new HashSet<>(matchScoreRepository.findFreshUserIdsByJobId(jobId));
        List<UUID> needComputeIds = distinctPublicUserIds.stream()
                .filter(uid -> !freshUserIds.contains(uid))
                .toList();

        if (!needComputeIds.isEmpty()) {
            List<UUID> toComputeIds = needComputeIds;
            if (needComputeIds.size() > maxRecomputePerRequest) {
                int remaining = needComputeIds.size() - maxRecomputePerRequest;
                log.warn("NT-16: Đạt trần tính lại điểm khớp ({} ứng viên/request) cho jobId={}, còn {} ứng viên chưa tính lại",
                        maxRecomputePerRequest, jobId, remaining);
                toComputeIds = needComputeIds.subList(0, maxRecomputePerRequest);
            }

            if (!toComputeIds.isEmpty()) {
                log.info("NT-16: Tính toán lại điểm khớp cho {} ứng viên stale/mới của jobId={}", toComputeIds.size(), jobId);
                List<JobSkill> jobSkills = jobSkillRepository.findByJobId(jobId);
                OffsetDateTime now = OffsetDateTime.now();
                List<MatchScore> scoresToSave = new ArrayList<>(toComputeIds.size());

                List<MatchScore> existingScores = matchScoreRepository.findByJobId(jobId);
                Map<UUID, MatchScore> existingMap = existingScores.stream()
                        .collect(Collectors.toMap(MatchScore::getUserId, Function.identity(), (a, b) -> a));

                for (UUID candidateUserId : toComputeIds) {
                    List<CandidateSkillScore> candidateSkills = candidateSkillClient.getSkills(candidateUserId);
                    MatchCalculator.MatchResult matchResult = MatchCalculator.computeMatch(jobSkills, candidateSkills);

                    String detailJson = MatchDetailCodec.serialize(objectMapper, matchResult);
                    MatchScore entity = existingMap.get(candidateUserId);
                    if (entity != null) {
                        entity.setScore(matchResult.score());
                        entity.setBelowMinimum(matchResult.belowMinimum());
                        entity.setDetail(detailJson);
                        entity.setStale(false);
                        entity.setComputedAt(now);
                        scoresToSave.add(entity);
                    } else {
                        scoresToSave.add(new MatchScore(
                                jobId,
                                candidateUserId,
                                matchResult.score(),
                                matchResult.belowMinimum(),
                                detailJson,
                                false,
                                now
                        ));
                    }
                }
                matchScoreRepository.saveAll(scoresToSave);
            }
        }

        // 4. Khi có keyword: lấy điểm hợp lệ (đã lọc public, trần MAX_KEYWORD_SCAN_LIMIT), lọc keyword rồi phân trang trên bộ nhớ
        if (StringUtils.hasText(keyword)) {
            List<MatchScore> candidateScores = fetchTopScoresForPublicUsers(jobId, distinctPublicUserIds, MAX_KEYWORD_SCAN_LIMIT);
            if (candidateScores.isEmpty()) {
                return PageResult.of(List.of(), safePage, safeSize, 0L);
            }

            List<UUID> candidateIds = candidateScores.stream().map(MatchScore::getUserId).toList();
            Map<UUID, CandidateSummaryDto> summaryMap = fetchSummariesInBatches(candidateIds);
            String kw = keyword.toLowerCase(Locale.ROOT).trim();

            List<MatchScore> filteredScores = new ArrayList<>();
            for (MatchScore ms : candidateScores) {
                CandidateSummaryDto summary = summaryMap.get(ms.getUserId());
                String fullName = summary != null ? summary.fullName() : "Ứng viên " + ms.getUserId().toString().substring(0, 8);
                String headline = summary != null ? summary.headline() : null;
                String program = summary != null ? summary.program() : null;
                boolean matches = (fullName != null && fullName.toLowerCase(Locale.ROOT).contains(kw))
                        || (headline != null && headline.toLowerCase(Locale.ROOT).contains(kw))
                        || (program != null && program.toLowerCase(Locale.ROOT).contains(kw));
                if (matches) {
                    filteredScores.add(ms);
                }
            }

            long filteredTotal = filteredScores.size();
            int fromIndex = (int) Math.min((long) safePage * safeSize, filteredTotal);
            int toIndex = (int) Math.min((long) fromIndex + safeSize, filteredTotal);
            List<MatchScore> pageScores = filteredScores.subList(fromIndex, toIndex);
            List<MatchedCandidateCardResponse> cardResponses = toCardResponses(pageScores, summaryMap);

            long duration = System.currentTimeMillis() - startTime;
            log.info("[PERF] searchMatchedCandidates (keyword) for jobId={} returned {} items (total={}) in {}ms",
                    jobId, cardResponses.size(), filteredTotal, duration);

            return PageResult.of(cardResponses, safePage, safeSize, filteredTotal);
        }

        // 5. Không có keyword: phân trang DB lọc theo publicUserIds (chia lô an toàn nếu danh sách IN lớn)
        List<MatchScore> scoresOnPage;
        long totalElements;
        if (distinctPublicUserIds.size() <= IN_CLAUSE_CHUNK_SIZE) {
            Pageable pageable = PageRequest.of(safePage, safeSize);
            Page<MatchScore> matchScorePage = matchScoreRepository.findByJobIdAndUserIdInOrderByScoreDesc(
                    jobId, distinctPublicUserIds, pageable);
            scoresOnPage = matchScorePage.getContent();
            totalElements = matchScorePage.getTotalElements();
        } else {
            long endExclusive = (long) (safePage + 1) * safeSize;
            long total = 0L;
            List<MatchScore> mergedTop = new ArrayList<>();
            for (int start = 0; start < distinctPublicUserIds.size(); start += IN_CLAUSE_CHUNK_SIZE) {
                List<UUID> chunk = distinctPublicUserIds.subList(
                        start, Math.min(start + IN_CLAUSE_CHUNK_SIZE, distinctPublicUserIds.size()));
                int chunkLimit = (int) Math.min(Math.max(endExclusive, 1L), chunk.size());
                Page<MatchScore> chunkPage = matchScoreRepository.findByJobIdAndUserIdInOrderByScoreDesc(
                        jobId, chunk, PageRequest.of(0, chunkLimit));
                total += chunkPage.getTotalElements();
                mergedTop.addAll(chunkPage.getContent());
            }
            mergedTop.sort(SCORE_DESC_COMPARATOR);
            int fromIndex = (int) Math.min((long) safePage * safeSize, mergedTop.size());
            int toIndex = (int) Math.min((long) fromIndex + safeSize, mergedTop.size());
            scoresOnPage = mergedTop.subList(fromIndex, toIndex);
            totalElements = total;
        }

        if (scoresOnPage.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, totalElements);
        }

        List<UUID> userIdsOnPage = scoresOnPage.stream().map(MatchScore::getUserId).toList();
        Map<UUID, CandidateSummaryDto> summaryMap = fetchSummariesInBatches(userIdsOnPage);
        List<MatchedCandidateCardResponse> cardResponses = toCardResponses(scoresOnPage, summaryMap);

        long duration = System.currentTimeMillis() - startTime;
        log.info("[PERF] searchMatchedCandidates for jobId={} returned {} items in {}ms",
                jobId, cardResponses.size(), duration);

        return PageResult.of(cardResponses, safePage, safeSize, totalElements);
    }

    private List<MatchScore> fetchTopScoresForPublicUsers(UUID jobId, List<UUID> publicUserIds, int limit) {
        if (publicUserIds.size() <= IN_CLAUSE_CHUNK_SIZE) {
            return matchScoreRepository
                    .findByJobIdAndUserIdInOrderByScoreDesc(jobId, publicUserIds, PageRequest.of(0, limit))
                    .getContent();
        }
        List<MatchScore> merged = new ArrayList<>();
        for (int start = 0; start < publicUserIds.size(); start += IN_CLAUSE_CHUNK_SIZE) {
            List<UUID> chunk = publicUserIds.subList(
                    start, Math.min(start + IN_CLAUSE_CHUNK_SIZE, publicUserIds.size()));
            int chunkLimit = Math.min(limit, chunk.size());
            merged.addAll(matchScoreRepository
                    .findByJobIdAndUserIdInOrderByScoreDesc(jobId, chunk, PageRequest.of(0, chunkLimit))
                    .getContent());
        }
        merged.sort(SCORE_DESC_COMPARATOR);
        return merged.size() > limit ? merged.subList(0, limit) : merged;
    }

    private Map<UUID, CandidateSummaryDto> fetchSummariesInBatches(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, CandidateSummaryDto> summaryMap = new HashMap<>();
        for (int start = 0; start < userIds.size(); start += SUMMARY_BATCH_SIZE) {
            List<UUID> batch = userIds.subList(start, Math.min(start + SUMMARY_BATCH_SIZE, userIds.size()));
            List<CandidateSummaryDto> summaries = candidateSkillClient.getBatchSummaries(batch);
            if (summaries != null) {
                for (CandidateSummaryDto dto : summaries) {
                    if (dto != null && dto.userId() != null) {
                        summaryMap.putIfAbsent(dto.userId(), dto);
                    }
                }
            }
        }
        return summaryMap;
    }

    private List<MatchedCandidateCardResponse> toCardResponses(
            List<MatchScore> scores,
            Map<UUID, CandidateSummaryDto> summaryMap) {
        List<MatchedCandidateCardResponse> cardResponses = new ArrayList<>(scores.size());
        for (MatchScore ms : scores) {
            CandidateSummaryDto summary = summaryMap.get(ms.getUserId());
            String fullName = summary != null ? summary.fullName() : "Ứng viên " + ms.getUserId().toString().substring(0, 8);
            String headline = summary != null ? summary.headline() : null;
            String avatarUrl = summary != null ? summary.avatarUrl() : null;
            String program = summary != null ? summary.program() : null;
            Integer overallScore = summary != null ? summary.overallScore() : 0;
            List<CandidateSummaryDto.SkillItemDto> candidateSkills = summary != null ? summary.skills() : List.of();

            MatchDetailCodec.ParsedDetail detailParsed = MatchDetailCodec.parse(objectMapper, ms.getDetail());

            cardResponses.add(new MatchedCandidateCardResponse(
                    ms.getUserId(),
                    fullName,
                    headline,
                    avatarUrl,
                    program,
                    overallScore,
                    ms.getScore(),
                    ms.isBelowMinimum(),
                    detailParsed.met(),
                    detailParsed.missing(),
                    candidateSkills
            ));
        }
        return cardResponses;
    }

    private void verifyHrCanManagePrivateJob(Job job, UserPrincipal principal) {
        if (job == null || principal == null || principal.getId() == null) {
            return;
        }
        if (jobOwnershipGuard != null) {
            jobOwnershipGuard.verifyHrCanManageJob(job, principal);
            return;
        }
        if (job.getVisibility() == JobVisibility.PRIVATE) {
            UUID ownerHrId = JobOwnershipGuard.resolveOwnerHrId(job);
            if (ownerHrId != null && !ownerHrId.equals(principal.getId())) {
                throw new ForbiddenException(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);
            }
        }
    }

    private boolean isCompanyLocked(UUID companyId) {
        if (companyRepository == null || companyId == null) {
            return false;
        }
        Company company = companyRepository.findById(companyId).orElse(null);
        return company != null && company.getStatus() == CompanyStatus.LOCKED;
    }
}
