package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminScoreWeightService {

    private final ScoreWeightRepository scoreWeightRepository;
    private final AdminChangeLogService changeLogService;
    private SkillScoreRepository skillScoreRepository;
    private SkillRecomputeService skillRecomputeService;
    private AssessmentNotificationClient notificationClient;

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

        recomputeAllUsersAfterWeightChange();

        return updated;
    }

    private void recomputeAllUsersAfterWeightChange() {
        if (skillScoreRepository == null || skillRecomputeService == null) {
            return;
        }
        List<UUID> userIds = skillScoreRepository.findDistinctUserIds();
        for (UUID userId : userIds) {
            skillRecomputeService.recomputeComposite(userId);
        }
        if (notificationClient != null && !userIds.isEmpty()) {
            List<UUID> targets = List.copyOf(userIds);
            long minuteBucket = Instant.now().getEpochSecond() / 60L;
            Runnable dispatch = () -> CompletableFuture.runAsync(() -> {
                for (UUID targetUserId : targets) {
                    if (targetUserId == null) continue;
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
            });
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        dispatch.run();
                    }
                });
            } else {
                dispatch.run();
            }
        }
    }

    @Transactional
    public ScoreWeight updateSingleWeight(String source, BigDecimal weight, UUID adminId) {
        validateSource(source);
        validateWeight(weight);

        ScoreWeight scoreWeight = scoreWeightRepository.findBySource(source)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy trọng số cho nguồn: " + source));

        BigDecimal oldWeight = scoreWeight.getWeight();
        scoreWeight.setWeight(weight);
        scoreWeight.setUpdatedAt(OffsetDateTime.now());
        scoreWeight.setUpdatedBy(adminId);

        ScoreWeight saved = scoreWeightRepository.save(scoreWeight);

        changeLogService.logChange("WEIGHT", saved.getId(), source,
                oldWeight.toString(), weight.toString(), adminId);

        recomputeAllUsersAfterWeightChange();

        return saved;
    }

    @Transactional
    public void initializeDefaultWeights(UUID adminId) {
        // Initialize with equal weights if table is empty
        long count = scoreWeightRepository.count();
        if (count == 0) {
            BigDecimal equalWeight = BigDecimal.valueOf(25); // 100 / 4 sources
            for (String source : VALID_SOURCES) {
                ScoreWeight weight = ScoreWeight.builder()
                        .source(source)
                        .weight(equalWeight)
                        .updatedAt(OffsetDateTime.now())
                        .updatedBy(adminId)
                        .build();
                scoreWeightRepository.save(weight);
            }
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

        // Check for duplicate sources
        long uniqueSources = requests.stream()
                .map(WeightUpdateRequest::source)
                .distinct()
                .count();
        if (uniqueSources != requests.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nguồn bằng chứng bị trùng lặp");
        }

        // Check all required sources are present
        for (String source : VALID_SOURCES) {
            boolean found = requests.stream().anyMatch(r -> r.source().equals(source));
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