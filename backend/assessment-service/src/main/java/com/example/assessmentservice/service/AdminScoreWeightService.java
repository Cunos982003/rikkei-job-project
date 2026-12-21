package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminScoreWeightService {

    private static final int RECOMPUTE_BATCH_SIZE = 50;

    private final ScoreWeightRepository scoreWeightRepository;
    private final AdminChangeLogService changeLogService;
    private SkillScoreRepository skillScoreRepository;
    private SkillRecomputeService skillRecomputeService;
    private AssessmentNotificationClient notificationClient;
    private TransactionTemplate requiresNewTx;
    private final ExecutorService recomputeExecutor = new ThreadPoolExecutor(
            1,
            1,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),
            r -> {
                Thread t = new Thread(r, "score-weight-recompute");
                t.setDaemon(true);
                return t;
            });

    @PreDestroy
    void shutdownExecutor() {
        recomputeExecutor.shutdown();
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            TransactionTemplate tpl = new TransactionTemplate(transactionManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = tpl;
        }
    }

    @Autowired(required = false)
    public void setSkillScoreRepository(SkillScoreRepository skillScoreRepository) {
        this.skillScoreRepository = skillScoreRepository;
    }

    @Autowired(required = false)
    public void setSkillRecomputeService(SkillRecomputeService skillRecomputeService) {
        this.skillRecomputeService = skillRecomputeService;
    }

    @Autowired(required = false)
    public void setNotificationClient(AssessmentNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    private static final List<String> VALID_SOURCES = List.of("LMS", "EXAM", "INTERNSHIP", "MENTOR");

    public List<ScoreWeight> getAllWeights() {
        return scoreWeightRepository.findAllByOrderBySourceAsc();
    }

    @Transactional
    public List<ScoreWeight> updateWeights(List<WeightUpdateRequest> requests, UUID adminId) {
        // Validate all requests first
        validateWeightRequests(requests);

        // Check sum equals 100
        BigDecimal total = requests.stream()
                .map(WeightUpdateRequest::weight)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (total.compareTo(BigDecimal.valueOf(100)) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Tổng trọng số phải bằng 100, hiện tại: " + total);
        }

        // Get current weights for change log
        List<ScoreWeight> currentWeights = scoreWeightRepository.findAll();
        Map<String, BigDecimal> oldWeights = currentWeights.stream()
                .collect(Collectors.toMap(ScoreWeight::getSource, ScoreWeight::getWeight));

        // Extract weights for each source
        BigDecimal lmsWeight = requests.stream().filter(r -> "LMS".equalsIgnoreCase(r.source())).map(WeightUpdateRequest::weight).findFirst().orElse(BigDecimal.ZERO);
        BigDecimal examWeight = requests.stream().filter(r -> "EXAM".equalsIgnoreCase(r.source())).map(WeightUpdateRequest::weight).findFirst().orElse(BigDecimal.ZERO);
        BigDecimal internshipWeight = requests.stream().filter(r -> "INTERNSHIP".equalsIgnoreCase(r.source())).map(WeightUpdateRequest::weight).findFirst().orElse(BigDecimal.ZERO);
        BigDecimal mentorWeight = requests.stream().filter(r -> "MENTOR".equalsIgnoreCase(r.source())).map(WeightUpdateRequest::weight).findFirst().orElse(BigDecimal.ZERO);

        // Update all weights in a single statement to avoid trigger firing on intermediate states
        scoreWeightRepository.updateAllWeights(lmsWeight, examWeight, internshipWeight, mentorWeight, adminId);

        // Fetch updated weights and log changes
        List<ScoreWeight> updated = scoreWeightRepository.findAllByOrderBySourceAsc();
        for (ScoreWeight sw : updated) {
            BigDecimal oldWeight = oldWeights.get(sw.getSource());
            if (oldWeight != null && oldWeight.compareTo(sw.getWeight()) != 0) {
                changeLogService.logChange("WEIGHT", sw.getId(), sw.getSource(),
                        oldWeight.toString(), sw.getWeight().toString(), adminId);
            }
        }

        scheduleBulkRecomputeAfterCommit();

        return updated;
    }

    private void scheduleBulkRecomputeAfterCommit() {
        if (skillScoreRepository == null || skillRecomputeService == null) {
            return;
        }
        long minuteBucket = Instant.now().getEpochSecond() / 60L;
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        Runnable submit = () -> {
            try {
                recomputeExecutor.execute(() -> {
                    if (mdcContext != null) {
                        MDC.setContextMap(mdcContext);
                    }
                    try {
                        runBulkRecompute(minuteBucket);
                    } catch (Exception ex) {
                        log.error("Bulk recompute after score weight change failed: {}", ex.getMessage(), ex);
                    } finally {
                        MDC.clear();
                    }
                });
            } catch (RejectedExecutionException ex) {
                log.warn("Bulk score-weight recompute queue is full; skipping duplicate request");
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit.run();
                }
            });
        } else {
            submit.run();
        }
    }

    void runBulkRecompute(long minuteBucket) {
        List<UUID> userIds = skillScoreRepository.findDistinctUserIds();
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (int start = 0; start < userIds.size(); start += RECOMPUTE_BATCH_SIZE) {
            int end = Math.min(start + RECOMPUTE_BATCH_SIZE, userIds.size());
            List<UUID> batch = userIds.subList(start, end);
            for (UUID targetUserId : batch) {
                if (targetUserId == null) {
                    continue;
                }
                try {
                    if (requiresNewTx != null) {
                        requiresNewTx.executeWithoutResult(status -> skillRecomputeService.recomputeComposite(targetUserId));
                    } else {
                        skillRecomputeService.recomputeComposite(targetUserId);
                    }
                    if (notificationClient != null) {
                        notificationClient.sendNotification(
                                targetUserId,
                                "CANDIDATE",
                                "PROFILE_REVIEWED",
                                "Điểm kỹ năng tổng hợp đã được tính lại",
                                "Quản trị viên vừa cập nhật trọng số đánh giá kỹ năng toàn hệ thống. Hồ sơ điểm năng lực của bạn đã được đồng bộ lại.",
                                "/profile/skills",
                                Map.of("kind", "SCORE_WEIGHT_UPDATED"),
                                "score-weight-recompute:" + targetUserId + ":" + minuteBucket);
                    }
                } catch (Exception ex) {
                    log.warn("Failed to recompute composite score for user {} after weight update: {}", targetUserId, ex.getMessage());
                }
            }
        }
    }

    @Transactional
    public ScoreWeight updateSingleWeight(String source, BigDecimal weight, UUID adminId) {
        validateSource(source);
        validateWeight(weight);

        String normalizedSource = source.trim().toUpperCase();
        ScoreWeight scoreWeight = scoreWeightRepository.findBySource(normalizedSource)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy trọng số cho nguồn: " + normalizedSource));

        BigDecimal oldWeight = scoreWeight.getWeight();
        if (oldWeight != null && oldWeight.compareTo(weight) == 0) {
            return scoreWeight;
        }
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Không thể cập nhật đơn lẻ 1 trọng số vì tổng trọng số phải luôn bằng 100. Vui lòng cập nhật đồng thời cả 4 nguồn (LMS, EXAM, INTERNSHIP, MENTOR).");
    }

    @Transactional
    public void initializeDefaultWeights(UUID adminId) {
        // Initialize with equal weights in a single statement so the SUM=100 trigger passes
        long count = scoreWeightRepository.count();
        if (count == 0) {
            scoreWeightRepository.insertDefaultWeights(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    adminId
            );
        }
    }

    private void validateWeightRequests(List<WeightUpdateRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách trọng số không được rỗng");
        }

        // Check all sources are valid and no duplicates
        for (WeightUpdateRequest req : requests) {
            validateSource(req.source());
            validateWeight(req.weight());
        }

        // Check for duplicate sources (case-insensitive)
        long uniqueSources = requests.stream()
                .map(r -> r.source().trim().toUpperCase())
                .distinct()
                .count();
        if (uniqueSources != requests.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nguồn bằng chứng bị trùng lặp");
        }

        // Check all required sources are present (case-insensitive)
        for (String source : VALID_SOURCES) {
            boolean found = requests.stream()
                    .anyMatch(r -> r.source().trim().toUpperCase().equals(source));
            if (!found) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Thiếu trọng số cho nguồn: " + source);
            }
        }
    }

    private void validateSource(String source) {
        if (source == null || source.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nguồn bằng chứng là bắt buộc");
        }
        if (!VALID_SOURCES.contains(source.trim().toUpperCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nguồn không hợp lệ. Chỉ chấp nhận: " + String.join(", ", VALID_SOURCES));
        }
    }

    private void validateWeight(BigDecimal weight) {
        if (weight == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trọng số là bắt buộc");
        }
        if (weight.compareTo(BigDecimal.ZERO) < 0 || weight.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Trọng số phải nằm trong khoảng 0-100");
        }
    }

    public record WeightUpdateRequest(String source, BigDecimal weight) {}
}