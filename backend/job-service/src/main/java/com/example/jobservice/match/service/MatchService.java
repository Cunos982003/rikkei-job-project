package com.example.jobservice.match.service;

import com.example.jobservice.common.PageResult;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreId;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.*;
import com.example.jobservice.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final MatchScoreRepository matchScoreRepository;
    private final CandidateSkillClient candidateSkillClient;
    private final ObjectMapper objectMapper;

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

    public MatchResultResponse computeMatch(UUID jobId, UUID candidateUserId, UserPrincipal principal) {
        log.info("Tính toán điểm khớp cho jobId={}, candidateUserId={}, requester={}",
                jobId, candidateUserId, principal != null ? principal.getEmail() : "anonymous");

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
        } else if ("STAFF".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role)) {
            // STAFF / ADMIN được xem mọi JD
        } else if ("CANDIDATE".equalsIgnoreCase(role)) {
            // CANDIDATE chỉ xem được JD APPROVED và candidateUserId PHẢI là id của chính họ
            if (job.getStatus() != JobStatus.APPROVED) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
            if (principal == null || principal.getId() == null || !principal.getId().equals(candidateUserId)) {
                throw new ForbiddenException("Không có quyền xem điểm khớp của ứng viên khác");
            }
        } else {
            if (job.getStatus() != JobStatus.APPROVED) {
                throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng");
            }
        }

        // Tối ưu NT-16: Kiểm tra cache match_scores trước nếu không bị stale
        MatchScoreId scoreId = new MatchScoreId(jobId, candidateUserId);
        MatchScore cachedEntity = matchScoreRepository.findById(scoreId).orElse(null);
        if (cachedEntity != null && !cachedEntity.isStale()) {
            log.info("Lấy điểm khớp từ cache match_scores cho jobId={}, candidateUserId={}", jobId, candidateUserId);
            MatchDetailParsed detail = parseMatchDetail(cachedEntity.getDetail());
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
        String detailJson = serializeMatchDetail(matchResult);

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
        log.info("Tìm kiếm ứng viên theo JD: jobId={}, page={}, size={}, keyword={}", jobId, page, size, keyword);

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
        } else if (!"STAFF".equalsIgnoreCase(role) && !"ADMIN".equalsIgnoreCase(role)) {
            throw new ForbiddenException("Chỉ Nhà tuyển dụng hoặc Cán bộ mới có quyền tìm kiếm ứng viên theo JD");
        }

        // Bắt buộc size <= 50 (NT-16)
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);

        // 2. Lấy danh sách ID ứng viên công khai
        List<UUID> publicUserIds = candidateSkillClient.getPublicCandidateUserIds();
        if (publicUserIds == null || publicUserIds.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, 0L);
        }

        // 3. Tính toán lại cục bộ cho các dòng stale hoặc ứng viên mới
        Set<UUID> freshUserIds = new HashSet<>(matchScoreRepository.findFreshUserIdsByJobId(jobId));
        List<UUID> needComputeIds = publicUserIds.stream()
                .filter(uid -> !freshUserIds.contains(uid))
                .toList();

        if (!needComputeIds.isEmpty()) {
            log.info("NT-16: Tính toán lại điểm khớp cho {} ứng viên stale/mới của jobId={}", needComputeIds.size(), jobId);
            List<JobSkill> jobSkills = jobSkillRepository.findByJobId(jobId);
            OffsetDateTime now = OffsetDateTime.now();
            List<MatchScore> scoresToSave = new ArrayList<>();

            List<MatchScore> existingScores = matchScoreRepository.findByJobId(jobId);
            Map<UUID, MatchScore> existingMap = existingScores.stream()
                    .collect(Collectors.toMap(MatchScore::getUserId, Function.identity(), (a, b) -> a));

            for (UUID candidateUserId : needComputeIds) {
                List<CandidateSkillScore> candidateSkills = candidateSkillClient.getSkills(candidateUserId);
                MatchCalculator.MatchResult matchResult = MatchCalculator.computeMatch(jobSkills, candidateSkills);

                String detailJson = serializeMatchDetail(matchResult);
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

        // 4. Phân trang trực tiếp từ bảng đệm match_scores có index (job_id, score DESC)
        Pageable pageable = PageRequest.of(safePage, safeSize);
        Page<MatchScore> matchScorePage = matchScoreRepository.findByJobIdOrderByScoreDesc(jobId, pageable);

        List<MatchScore> scoresOnPage = matchScorePage.getContent();
        if (scoresOnPage.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, matchScorePage.getTotalElements());
        }

        List<UUID> userIdsOnPage = scoresOnPage.stream().map(MatchScore::getUserId).toList();

        // 5. Bulk fetch tóm tắt ứng viên từ profile-service (CHỐNG N+1)
        List<CandidateSummaryDto> summaries = candidateSkillClient.getBatchSummaries(userIdsOnPage);
        Map<UUID, CandidateSummaryDto> summaryMap = summaries.stream()
                .collect(Collectors.toMap(CandidateSummaryDto::userId, Function.identity(), (a, b) -> a));

        List<MatchedCandidateCardResponse> cardResponses = new ArrayList<>();
        for (MatchScore ms : scoresOnPage) {
            CandidateSummaryDto summary = summaryMap.get(ms.getUserId());
            String fullName = summary != null ? summary.fullName() : "Ứng viên " + ms.getUserId().toString().substring(0, 8);
            String headline = summary != null ? summary.headline() : null;
            String avatarUrl = summary != null ? summary.avatarUrl() : null;
            String program = summary != null ? summary.program() : null;
            Integer overallScore = summary != null ? summary.overallScore() : 0;
            List<CandidateSummaryDto.SkillItemDto> candidateSkills = summary != null ? summary.skills() : List.of();

            // Lọc từ khóa nếu có
            if (StringUtils.hasText(keyword)) {
                String kw = keyword.toLowerCase().trim();
                boolean matches = (fullName != null && fullName.toLowerCase().contains(kw))
                        || (headline != null && headline.toLowerCase().contains(kw))
                        || (program != null && program.toLowerCase().contains(kw));
                if (!matches) {
                    continue;
                }
            }

            MatchDetailParsed detailParsed = parseMatchDetail(ms.getDetail());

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

        long duration = System.currentTimeMillis() - startTime;
        log.info("[PERF] searchMatchedCandidates for jobId={} returned {} items in {}ms",
                jobId, cardResponses.size(), duration);

        return PageResult.of(cardResponses, safePage, safeSize, matchScorePage.getTotalElements());
    }

    private record MatchDetailParsed(List<MatchSkillItem> met, List<MatchSkillItem> missing) {}

    private MatchDetailParsed parseMatchDetail(String detailJson) {
        if (detailJson == null || detailJson.isBlank() || "{}".equals(detailJson)) {
            return new MatchDetailParsed(List.of(), List.of());
        }
        try {
            JsonNode node = objectMapper.readTree(detailJson);
            List<MatchSkillItem> met = parseSkillItemList(node.get("met"));
            List<MatchSkillItem> missing = parseSkillItemList(node.get("missing"));
            return new MatchDetailParsed(met, missing);
        } catch (Exception e) {
            return new MatchDetailParsed(List.of(), List.of());
        }
    }

    private List<MatchSkillItem> parseSkillItemList(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) return List.of();
        List<MatchSkillItem> items = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            String skillCode = item.hasNonNull("skillCode") ? item.get("skillCode").asText() : "";
            String skillName = item.hasNonNull("skillName") ? item.get("skillName").asText() : "";
            boolean required = item.hasNonNull("required") && item.get("required").asBoolean();
            int minScore = item.hasNonNull("minScore") ? item.get("minScore").asInt() : 0;
            int candidateScore = item.hasNonNull("candidateScore") ? item.get("candidateScore").asInt() : 0;
            int gap = item.hasNonNull("gap") ? item.get("gap").asInt() : 0;
            items.add(new MatchSkillItem(skillCode, skillName, required, minScore, candidateScore, gap));
        }
        return items;
    }

    private String serializeMatchDetail(MatchCalculator.MatchResult matchResult) {
        try {
            Map<String, Object> detailMap = new LinkedHashMap<>();
            detailMap.put("met", matchResult.met());
            detailMap.put("missing", matchResult.missing());
            return objectMapper.writeValueAsString(detailMap);
        } catch (Exception e) {
            return "{}";
        }
    }
}
