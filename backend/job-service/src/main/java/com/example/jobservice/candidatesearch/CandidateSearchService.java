package com.example.jobservice.candidatesearch;

import com.example.jobservice.candidatesearch.client.PublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.CandidateSearchItem;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.invitation.client.RecruitmentSyncClient;
import com.example.jobservice.invitation.domain.InvitationStatus;
import com.example.jobservice.invitation.domain.JobInvitation;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.MatchSkillItem;
import com.example.jobservice.match.service.MatchCalculator;
import com.example.jobservice.match.service.MatchDetailCodec;
import com.example.jobservice.security.UserPrincipal;
import com.example.jobservice.shortlist.domain.JobShortlist;
import com.example.jobservice.shortlist.domain.JobShortlistRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CandidateSearchService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CandidateSearchService.class);
    private static final int MAX_PAGE_SIZE = 50;
    private static final int INTERNAL_FETCH_LIMIT = 1500;
    private static final int BATCH_CHUNK_SIZE = 200;
    private static final int MATCH_IN_CHUNK_SIZE = 500;

    private final JobOwnershipGuard ownershipGuard;
    private final JobSkillRepository jobSkills;
    private final PublicCandidateClient candidates;
    private final JobShortlistRepository shortlists;
    private final JobInvitationRepository invitations;
    private final MatchScoreRepository matchScoreRepository;
    private final ObjectMapper objectMapper;
    private final RecruitmentSyncClient recruitmentSyncClient;

    public CandidateSearchService(
            JobOwnershipGuard ownershipGuard,
            JobSkillRepository jobSkills,
            PublicCandidateClient candidates,
            JobShortlistRepository shortlists,
            JobInvitationRepository invitations) {
        this(ownershipGuard, jobSkills, candidates, shortlists, invitations, null, null, null);
    }

    public CandidateSearchService(
            JobOwnershipGuard ownershipGuard,
            JobSkillRepository jobSkills,
            PublicCandidateClient candidates,
            JobShortlistRepository shortlists,
            JobInvitationRepository invitations,
            MatchScoreRepository matchScoreRepository,
            ObjectMapper objectMapper) {
        this(ownershipGuard, jobSkills, candidates, shortlists, invitations, matchScoreRepository, objectMapper, null);
    }

    @Autowired
    public CandidateSearchService(
            JobOwnershipGuard ownershipGuard,
            JobSkillRepository jobSkills,
            PublicCandidateClient candidates,
            JobShortlistRepository shortlists,
            JobInvitationRepository invitations,
            @Autowired(required = false) MatchScoreRepository matchScoreRepository,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) RecruitmentSyncClient recruitmentSyncClient) {
        this.ownershipGuard = ownershipGuard;
        this.jobSkills = jobSkills;
        this.candidates = candidates;
        this.shortlists = shortlists;
        this.invitations = invitations;
        this.matchScoreRepository = matchScoreRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.recruitmentSyncClient = recruitmentSyncClient;
    }

    public PageResult<CandidateSearchItem> search(
            UUID jobId,
            UserPrincipal principal,
            BigDecimal minScore,
            List<String> skillCodes,
            int page,
            int size) {
        return search(jobId, principal, minScore, skillCodes, null, page, size);
    }

    public PageResult<CandidateSearchItem> search(
            UUID jobId,
            UserPrincipal principal,
            BigDecimal minScore,
            List<String> skillCodes,
            String keyword,
            int page,
            int size) {

        ownershipGuard.approvedHrJob(jobId, principal);

        // NT-16: Bắt buộc phân trang với size <= 50
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        List<JobSkill> skills = jobSkills.findByJobId(jobId);

        // Chống N+1: tải shortlist và invitation của job chỉ bằng 2 query duy nhất
        Set<UUID> shortlistedIds = shortlists.findByJobId(jobId).stream()
                .map(JobShortlist::getUserId)
                .collect(Collectors.toSet());
        Map<UUID, InvitationStatus> invitationStatusByUser = invitations.findByJobId(jobId).stream()
                .collect(Collectors.toMap(JobInvitation::getCandidateUserId, JobInvitation::getStatus, (a, b) -> a));

        boolean hasSkillFilter = skillCodes != null && !skillCodes.isEmpty();
        boolean hasKeywordFilter = keyword != null && !keyword.isBlank();

        // Đường nhanh qua chỉ mục match_scores(job_id, score desc) khi dùng client nội bộ và không lọc text/mã kỹ năng
        if (matchScoreRepository != null && !hasSkillFilter && !hasKeywordFilter) {
            List<UUID> publicUserIds = candidates.listPublicUserIds();
            if (publicUserIds != null) {
                return searchWithIndexFastPath(
                        jobId, minScore, safePage, safeSize, skills,
                        publicUserIds, shortlistedIds, invitationStatusByUser);
            }
        }

        // Đường tổng quát (khi lọc theo skillCodes/keyword hoặc chạy test stub)
        List<PublicCandidate> publicCandidates = candidates.search(skillCodes, 0, INTERNAL_FETCH_LIMIT);
        if (hasKeywordFilter) {
            String kw = keyword.trim().toLowerCase();
            publicCandidates = publicCandidates.stream()
                    .filter(c -> matchesKeyword(c, kw))
                    .toList();
        }

        Map<UUID, MatchScore> cachedByUser = matchScoreRepository != null
                ? matchScoreRepository.findByJobId(jobId).stream()
                        .collect(Collectors.toMap(MatchScore::getUserId, Function.identity(), (a, b) -> a))
                : Collections.emptyMap();

        record ScoredCandidate(
                PublicCandidate candidate,
                BigDecimal score,
                boolean belowMinimum,
                MatchScore cachedRow,
                MatchCalculator.MatchResult computed) {}

        List<ScoredCandidate> matchedList = new ArrayList<>(publicCandidates.size());
        List<MatchScore> toSave = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();

        for (PublicCandidate candidate : publicCandidates) {
            MatchScore cached = cachedByUser.get(candidate.userId());
            BigDecimal score;
            boolean belowMin;
            MatchCalculator.MatchResult computed = null;

            if (cached != null && !cached.isStale()) {
                score = cached.getScore();
                belowMin = cached.isBelowMinimum();
            } else {
                computed = MatchCalculator.computeMatch(skills, candidate.skills());
                score = computed.score();
                belowMin = computed.belowMinimum();

                if (matchScoreRepository != null) {
                    String detailJson = MatchDetailCodec.serialize(objectMapper, computed);
                    if (cached != null) {
                        cached.setScore(score);
                        cached.setBelowMinimum(belowMin);
                        cached.setDetail(detailJson);
                        cached.setStale(false);
                        cached.setComputedAt(now);
                        toSave.add(cached);
                    } else {
                        toSave.add(new MatchScore(jobId, candidate.userId(), score, belowMin, detailJson, false, now));
                    }
                }
            }

            if (minScore != null && score.compareTo(minScore) < 0) {
                continue;
            }
            matchedList.add(new ScoredCandidate(candidate, score, belowMin, cached, computed));
        }

        if (matchScoreRepository != null && !toSave.isEmpty()) {
            if (!toSave.isEmpty()) {
                try {
                    matchScoreRepository.saveAll(toSave);
                } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                    log.debug("Concurrent match_scores insert ignored for jobId={}", jobId);
                }
            }
        }

        matchedList.sort(Comparator.comparing(ScoredCandidate::score).reversed());

        int from = Math.min(safePage * safeSize, matchedList.size());
        int to = Math.min(from + safeSize, matchedList.size());
        List<ScoredCandidate> pageSlice = matchedList.subList(from, to);
        List<UUID> pageUserIds = pageSlice.stream()
                .map(entry -> entry.candidate().userId())
                .toList();
        Map<UUID, String> applicationStatusByUser = fetchVisibleApplicationStatuses(jobId, pageUserIds);

        List<CandidateSearchItem> items = new ArrayList<>(pageSlice.size());
        for (ScoredCandidate entry : pageSlice) {
            List<MatchSkillItem> met;
            List<MatchSkillItem> missing;
            if (entry.computed() != null) {
                met = entry.computed().met();
                missing = entry.computed().missing();
            } else {
                MatchDetailCodec.ParsedDetail parsed = MatchDetailCodec.parse(objectMapper, entry.cachedRow().getDetail());
                met = parsed.met();
                missing = parsed.missing();
            }

            PublicCandidate c = entry.candidate();
            items.add(new CandidateSearchItem(
                    c.userId(),
                    c.fullName(),
                    c.avatarUrl(),
                    c.title(),
                    c.program(),
                    entry.score(),
                    entry.belowMinimum(),
                    met,
                    missing,
                    shortlistedIds.contains(c.userId()),
                    invitationStatusByUser.get(c.userId()),
                    applicationStatusByUser.get(c.userId())));
        }

        return PageResult.of(items, safePage, safeSize, matchedList.size());
    }

    private PageResult<CandidateSearchItem> searchWithIndexFastPath(
            UUID jobId,
            BigDecimal minScore,
            int safePage,
            int safeSize,
            List<JobSkill> skills,
            List<UUID> publicUserIds,
            Set<UUID> shortlistedIds,
            Map<UUID, InvitationStatus> invitationStatusByUser) {

        if (publicUserIds.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, 0L);
        }

        // Chỉ lấy và tính lại các dòng stale hoặc ứng viên công khai mới
        Set<UUID> freshIds = new HashSet<>(matchScoreRepository.findFreshUserIdsByJobId(jobId));
        List<UUID> needComputeIds = publicUserIds.stream()
                .filter(id -> !freshIds.contains(id))
                .toList();

        if (!needComputeIds.isEmpty()) {
            Map<UUID, MatchScore> existingMap = new HashMap<>();
            for (int start = 0; start < needComputeIds.size(); start += MATCH_IN_CHUNK_SIZE) {
                List<UUID> chunk = needComputeIds.subList(start, Math.min(start + MATCH_IN_CHUNK_SIZE, needComputeIds.size()));
                List<MatchScore> existingChunk = matchScoreRepository.findByJobIdAndUserIdIn(jobId, chunk);
                if (existingChunk != null) {
                    for (MatchScore ms : existingChunk) {
                        existingMap.putIfAbsent(ms.getUserId(), ms);
                    }
                }
            }

            OffsetDateTime now = OffsetDateTime.now();
            List<MatchScore> toSave = new ArrayList<>(needComputeIds.size());

            for (int start = 0; start < needComputeIds.size(); start += BATCH_CHUNK_SIZE) {
                List<UUID> chunkIds = needComputeIds.subList(start, Math.min(start + BATCH_CHUNK_SIZE, needComputeIds.size()));
                PublicCandidateClient.PublicCandidateBatchResult batchResult = candidates.getByUserIdsWithStatus(chunkIds);
                if (batchResult == null || batchResult.assessmentsDegraded()) {
                    continue;
                }
                List<PublicCandidate> chunkCandidates = batchResult.items();
                Map<UUID, PublicCandidate> candMap = chunkCandidates != null
                        ? chunkCandidates.stream().collect(Collectors.toMap(PublicCandidate::userId, Function.identity(), (a, b) -> a))
                        : Collections.emptyMap();

                for (UUID uid : chunkIds) {
                    PublicCandidate cand = candMap.get(uid);
                    if (cand == null) {
                        continue;
                    }
                    List<CandidateSkillScore> candSkills = cand.skills() != null ? cand.skills() : List.of();
                    MatchCalculator.MatchResult computed = MatchCalculator.computeMatch(skills, candSkills);
                    String detailJson = MatchDetailCodec.serialize(objectMapper, computed);

                    MatchScore entity = existingMap.get(uid);
                    if (entity != null) {
                        entity.setScore(computed.score());
                        entity.setBelowMinimum(computed.belowMinimum());
                        entity.setDetail(detailJson);
                        entity.setStale(false);
                        entity.setComputedAt(now);
                        toSave.add(entity);
                    } else {
                        toSave.add(new MatchScore(jobId, uid, computed.score(), computed.belowMinimum(), detailJson, false, now));
                    }
                }
            }
            if (!toSave.isEmpty()) {
                try {
                    matchScoreRepository.saveAll(toSave);
                } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                    log.debug("Concurrent match_scores insert ignored for jobId={}", jobId);
                }
            }
        }

        // Truy vấn trực tiếp qua chỉ mục B-Tree (job_id, score DESC) chỉ đọc đúng 1 trang (<= 50 dòng), chunk IN (:userIds) <= 500
        Page<MatchScore> pageScores = publicUserIds.size() <= MATCH_IN_CHUNK_SIZE
                ? matchScoreRepository.findFreshByJobIdForUsers(
                        jobId, publicUserIds, minScore, PageRequest.of(safePage, safeSize))
                : fetchFreshScoresChunked(jobId, publicUserIds, minScore, safePage, safeSize);

        List<MatchScore> scoresOnPage = pageScores.getContent();
        if (scoresOnPage.isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, pageScores.getTotalElements());
        }

        List<UUID> pageIds = scoresOnPage.stream().map(MatchScore::getUserId).toList();
        List<PublicCandidate> summaries = candidates.getByUserIds(pageIds);
        Map<UUID, PublicCandidate> summaryMap = summaries != null
                ? summaries.stream().collect(Collectors.toMap(PublicCandidate::userId, Function.identity(), (a, b) -> a))
                : Collections.emptyMap();
        Map<UUID, String> applicationStatusByUser = fetchVisibleApplicationStatuses(jobId, pageIds);

        List<CandidateSearchItem> items = new ArrayList<>(scoresOnPage.size());
        for (MatchScore ms : scoresOnPage) {
            PublicCandidate c = summaryMap.get(ms.getUserId());
            if (c == null) continue;
            MatchDetailCodec.ParsedDetail parsed = MatchDetailCodec.parse(objectMapper, ms.getDetail());
            items.add(new CandidateSearchItem(
                    c.userId(),
                    c.fullName(),
                    c.avatarUrl(),
                    c.title(),
                    c.program(),
                    ms.getScore(),
                    ms.isBelowMinimum(),
                    parsed.met(),
                    parsed.missing(),
                    shortlistedIds.contains(c.userId()),
                    invitationStatusByUser.get(c.userId()),
                    applicationStatusByUser.get(c.userId())));
        }

        return PageResult.of(items, safePage, safeSize, pageScores.getTotalElements());
    }

    private Page<MatchScore> fetchFreshScoresChunked(
            UUID jobId,
            List<UUID> publicUserIds,
            BigDecimal minScore,
            int safePage,
            int safeSize) {
        int needed = Math.max(1, (safePage + 1) * safeSize);
        List<MatchScore> merged = new ArrayList<>();
        long totalElements = 0L;
        for (int start = 0; start < publicUserIds.size(); start += MATCH_IN_CHUNK_SIZE) {
            List<UUID> chunk = publicUserIds.subList(start, Math.min(start + MATCH_IN_CHUNK_SIZE, publicUserIds.size()));
            Page<MatchScore> chunkPage = matchScoreRepository.findFreshByJobIdForUsers(
                    jobId, chunk, minScore, PageRequest.of(0, needed));
            if (chunkPage != null) {
                totalElements += chunkPage.getTotalElements();
                merged.addAll(chunkPage.getContent());
            }
        }
        merged.sort(Comparator.comparing(MatchScore::getScore, Comparator.nullsLast(Comparator.reverseOrder())));
        int from = Math.min(safePage * safeSize, merged.size());
        int to = Math.min(from + safeSize, merged.size());
        return new org.springframework.data.domain.PageImpl<>(
                merged.subList(from, to),
                PageRequest.of(safePage, safeSize),
                totalElements);
    }

    private Map<UUID, String> fetchVisibleApplicationStatuses(UUID jobId, List<UUID> userIds) {
        if (recruitmentSyncClient == null || userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> raw = recruitmentSyncClient.getApplicationStatusesByJob(jobId, userIds);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> visible = new HashMap<>(raw.size());
        for (Map.Entry<UUID, String> entry : raw.entrySet()) {
            String status = entry.getValue();
            if (status == null || status.isBlank()) {
                continue;
            }
            String normalized = status.trim().toUpperCase(Locale.ROOT);
            // Ẩn trạng thái REJECTED và WITHDRAWN để HR không thấy dấu vết ứng viên đã bị từ chối hoặc rút đơn
            if ("REJECTED".equals(normalized) || "WITHDRAWN".equals(normalized)) {
                continue;
            }
            visible.put(entry.getKey(), normalized);
        }
        return visible;
    }

    private boolean matchesKeyword(PublicCandidate c, String kw) {
        if (c.fullName() != null && c.fullName().toLowerCase().contains(kw)) return true;
        if (c.title() != null && c.title().toLowerCase().contains(kw)) return true;
        if (c.program() != null && c.program().toLowerCase().contains(kw)) return true;
        if (c.skills() != null) {
            for (CandidateSkillScore s : c.skills()) {
                if (s.skillName() != null && s.skillName().toLowerCase().contains(kw)) return true;
                if (s.skillCode() != null && s.skillCode().toLowerCase().contains(kw)) return true;
            }
        }
        return false;
    }
}
