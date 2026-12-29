package com.example.learningservice.service.impl;

import com.example.learningservice.client.AuthServiceClient;
import com.example.learningservice.client.LearningNotificationClient;
import com.example.learningservice.client.LmsClient;
import com.example.learningservice.client.ProfileServiceClient;
import com.example.learningservice.exception.BusinessException;
import com.example.learningservice.model.dto.lms.LmsCourseDto;
import com.example.learningservice.model.dto.lms.LmsEnrollmentDto;
import com.example.learningservice.model.dto.request.EnrollmentRequest;
import com.example.learningservice.model.dto.response.EnrollmentResponse;
import com.example.learningservice.model.dto.response.GapAnalysisResponse;
import com.example.learningservice.model.dto.response.GapItemResponse;
import com.example.learningservice.model.dto.response.ProfileSkillResponse;
import com.example.learningservice.model.dto.response.RefreshEnrollmentsResponse;
import com.example.learningservice.model.dto.response.SkillCourseSuggestionResponse;
import com.example.learningservice.model.dto.response.SuggestedCourseItemResponse;
import com.example.learningservice.model.entity.Enrollment;
import com.example.learningservice.model.entity.EnrollmentStatus;
import com.example.learningservice.model.entity.GapPriority;
import com.example.learningservice.model.entity.LearningPathStatus;
import com.example.learningservice.model.entity.LearningPathStep;
import com.example.learningservice.model.entity.SkillCourseMapping;
import com.example.learningservice.model.entity.StepStatus;
import com.example.learningservice.model.entity.TargetPosition;
import com.example.learningservice.repository.EnrollmentRepository;
import com.example.learningservice.repository.LearningPathRepository;
import com.example.learningservice.repository.LearningPathStepRepository;
import com.example.learningservice.repository.SkillCourseMappingRepository;
import com.example.learningservice.repository.TargetPositionRepository;
import com.example.learningservice.service.CourseSuggestionService;
import com.example.learningservice.service.GapAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CourseSuggestionServiceImpl implements CourseSuggestionService {

    private final GapAnalysisService gapAnalysisService;
    private final SkillCourseMappingRepository skillCourseMappingRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final com.example.learningservice.repository.CandidateTargetRepository candidateTargetRepository;
    private final TargetPositionRepository targetPositionRepository;
    private final ProfileServiceClient profileServiceClient;
    private final LmsClient lmsClient;
    private final LearningPathRepository learningPathRepository;
    private final LearningPathStepRepository learningPathStepRepository;
    private LearningNotificationClient notificationClient;
    private AuthServiceClient authServiceClient;
    private TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNotificationClient(LearningNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAuthServiceClient(AuthServiceClient authServiceClient) {
        this.authServiceClient = authServiceClient;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    private <T> T executeInTx(Supplier<T> action) {
        return transactionTemplate != null
                ? transactionTemplate.execute(status -> action.get())
                : action.get();
    }

    @Override
    public List<SkillCourseSuggestionResponse> getSuggestionsForCandidate(UUID userId, String authHeader) {
        log.info("Lấy danh sách khóa học gợi ý theo kỹ năng thiếu cho userId: {}", userId);

        List<GapItemResponse> missingSkills = new ArrayList<>();

        // 1. Chỉ gọi phân tích nếu ứng viên đã chọn mục tiêu (tránh throw exception gây rollback transaction)
        var targetOpt = candidateTargetRepository.findByUserId(userId);
        if (targetOpt.isPresent()) {
            try {
                GapAnalysisResponse gapAnalysis = gapAnalysisService.analyzeGap(userId, null, authHeader);
                if (gapAnalysis != null && gapAnalysis.getItems() != null) {
                    missingSkills = gapAnalysis.getItems().stream()
                            .filter(item -> item.getGap() != null && item.getGap() > 0)
                            .collect(Collectors.toList());
                }
            } catch (Exception e) {
                log.warn("Lỗi khi phân tích gap theo mục tiêu đã lưu ({}).", e.getMessage());
            }
        } else {
            log.info("Ứng viên userId={} chưa thiết lập mục tiêu nghề nghiệp. Kích hoạt fallback phân tích theo vị trí chuẩn.", userId);
        }

        // Dự phòng thông minh: Nếu ứng viên chưa chọn mục tiêu hoặc chưa có gap -> Lấy từ vị trí mục tiêu mặc định
        if (missingSkills.isEmpty()) {
            List<TargetPosition> positions = targetPositionRepository.findAll();
            if (!positions.isEmpty()) {
                TargetPosition defaultPos = positions.get(0); // Java Backend Fresher
                List<ProfileSkillResponse> userSkills = Collections.emptyList();
                try {
                    List<ProfileSkillResponse> fetched = profileServiceClient.getCandidateSkills(userId, authHeader);
                    if (fetched != null) {
                        userSkills = fetched;
                    }
                } catch (Exception e) {
                    log.warn("Lỗi khi lấy kỹ năng hồ sơ ở luồng gợi ý dự phòng cho userId={}: {}", userId, e.getMessage());
                }
                Map<String, Integer> userScoreMap = userSkills.stream()
                        .filter(s -> s != null && s.getSkillCode() != null)
                        .collect(Collectors.toMap(
                                ProfileSkillResponse::getSkillCode,
                                s -> s.getVerifiedScore() != null ? s.getVerifiedScore() : 0,
                                (a, b) -> a));

                if (defaultPos.getSkills() != null) {
                    missingSkills = defaultPos.getSkills().stream()
                            .map(ps -> {
                                String code = ps.getId() != null ? ps.getId().getSkillId() : ps.getSkillName();
                                int current = userScoreMap.getOrDefault(code, 0);
                                int gap = Math.max(0, ps.getMinScore() - current);
                                return GapItemResponse.builder()
                                        .skillId(code)
                                        .skillName(ps.getSkillName())
                                        .required(ps.getMinScore())
                                        .current(current)
                                        .gap(gap > 0 ? gap : 15) // đảm bảo có khóa học gợi ý
                                        .priority(GapPriority.HIGH)
                                        .build();
                            })
                            .collect(Collectors.toList());
                }
            }
        }

        if (missingSkills.isEmpty()) {
            log.info("Không tìm thấy kỹ năng nào cần gợi ý khóa học");
            return Collections.emptyList();
        }

        // 2. Lấy danh sách ánh xạ khóa học từ DB
        List<String> missingSkillIds = missingSkills.stream()
                .map(GapItemResponse::getSkillId)
                .distinct()
                .toList();

        List<SkillCourseMapping> allMappings = skillCourseMappingRepository.findBySkillIdIn(missingSkillIds);
        Map<String, List<SkillCourseMapping>> mappingsBySkill = allMappings.stream()
                .collect(Collectors.groupingBy(SkillCourseMapping::getSkillId));

        // 3. Lấy thông tin bổ sung từ Mock LMS (nếu khả dụng)
        List<LmsCourseDto> mockCourses = lmsClient.getCourses();
        Map<String, LmsCourseDto> mockCourseMap = mockCourses.stream()
                .filter(c -> c != null && c.getCourseId() != null)
                .collect(Collectors.toMap(LmsCourseDto::getCourseId, Function.identity(), (a, b) -> a));

        // 4. Lấy các khóa học ứng viên hiện tại đã ghi danh
        List<Enrollment> userEnrollments = enrollmentRepository.findByUserId(userId);
        Map<String, Enrollment> enrollmentByCourseId = userEnrollments.stream()
                .collect(Collectors.toMap(Enrollment::getLmsCourseId, Function.identity(), (a, b) -> a));

        // 5. Tổng hợp gợi ý cho từng kỹ năng thiếu
        List<SkillCourseSuggestionResponse> result = new ArrayList<>();

        for (GapItemResponse gapItem : missingSkills) {
            String skillId = gapItem.getSkillId();
            int currentScore = gapItem.getCurrent() != null ? gapItem.getCurrent() : 0;

            List<SkillCourseMapping> skillMappings = mappingsBySkill.getOrDefault(skillId, Collections.emptyList());

            // Lọc các khóa học phù hợp với bậc hiện tại của ứng viên:
            List<SkillCourseMapping> suitableMappings = skillMappings.stream()
                    .filter(m -> currentScore >= m.getLevelFrom() && currentScore <= m.getLevelTo())
                    .toList();

            if (suitableMappings.isEmpty()) {
                suitableMappings = skillMappings;
            }

            List<SuggestedCourseItemResponse> suggestedCourses = suitableMappings.stream()
                    .map(mapping -> {
                        String courseId = mapping.getLmsCourseId();
                        LmsCourseDto lmsCourse = mockCourseMap.get(courseId);
                        Enrollment userEnr = enrollmentByCourseId.get(courseId);

                        return SuggestedCourseItemResponse.builder()
                                .lmsCourseId(courseId)
                                .courseName(mapping.getCourseName())
                                .lessonHint(mapping.getLessonHint())
                                .levelFrom(mapping.getLevelFrom())
                                .levelTo(mapping.getLevelTo())
                                .level(lmsCourse != null && lmsCourse.getLevel() != null ? lmsCourse.getLevel() : "Tiêu chuẩn")
                                .isEnrolled(userEnr != null)
                                .enrollmentId(userEnr != null ? userEnr.getId() : null)
                                .enrollmentStatus(userEnr != null ? userEnr.getStatus() : null)
                                .progress(userEnr != null ? userEnr.getProgress() : null)
                                .score(userEnr != null ? userEnr.getScore() : null)
                                .enrolledAt(userEnr != null ? userEnr.getEnrolledAt() : null)
                                .completedAt(userEnr != null ? userEnr.getCompletedAt() : null)
                                .build();
                    })
                    .toList();

            result.add(SkillCourseSuggestionResponse.builder()
                    .skillId(gapItem.getSkillId())
                    .skillName(gapItem.getSkillName())
                    .requiredScore(gapItem.getRequired())
                    .currentScore(gapItem.getCurrent())
                    .gap(gapItem.getGap())
                    .priority(gapItem.getPriority())
                    .courses(suggestedCourses)
                    .build());
        }

        return result;
    }

    @Override
    public EnrollmentResponse enrollCourse(UUID userId, EnrollmentRequest request) {
        String lmsCourseId = request.getLmsCourseId().trim();
        String skillId = request.getSkillId().trim();
        log.info("Ứng viên userId={} thực hiện ghi danh khóa học lmsCourseId={} cho skillId={}", userId, lmsCourseId, skillId);

        // 1. AC2: Kiểm tra ghi danh trùng -> 409 Conflict
        if (enrollmentRepository.existsByUserIdAndLmsCourseId(userId, lmsCourseId)) {
            log.warn("Ứng viên userId={} đã ghi danh khóa học {} trước đó", userId, lmsCourseId);
            throw new BusinessException(
                    "Bạn đã ghi danh khóa học " + lmsCourseId + " này rồi (không được ghi danh trùng).",
                    HttpStatus.CONFLICT
            );
        }

        // 1b. M2-01: Bắt buộc tồn tại ánh xạ hợp lệ (skillId, lmsCourseId) trước khi gọi LMS hay lưu DB
        SkillCourseMapping verifiedMapping = skillCourseMappingRepository
                .findBySkillIdAndLmsCourseId(skillId, lmsCourseId)
                .orElseThrow(() -> new BusinessException(
                        "Khóa học " + lmsCourseId + " chưa được ánh xạ hợp lệ với kỹ năng " + skillId + ".",
                        HttpStatus.BAD_REQUEST
                ));

        // 2. AC4: Gọi Mock LMS POST /lms/enrollments NGOÀI DB transaction
        LmsEnrollmentDto lmsRes = lmsClient.enrollCourse(resolveLmsStudentId(userId), lmsCourseId);

        // 3. Lưu vào cơ sở dữ liệu trong transaction ngắn và chống race condition
        Enrollment saved;
        try {
            saved = executeInTx(() -> {
                if (enrollmentRepository.existsByUserIdAndLmsCourseId(userId, lmsCourseId)) {
                    throw new BusinessException(
                            "Bạn đã ghi danh khóa học " + lmsCourseId + " này rồi (không được ghi danh trùng).",
                            HttpStatus.CONFLICT
                    );
                }
                Enrollment enrollment = Enrollment.builder()
                        .userId(userId)
                        .lmsCourseId(lmsCourseId)
                        .skillId(skillId)
                        .status(EnrollmentStatus.IN_PROGRESS)
                        .progress(lmsRes != null && lmsRes.getProgress() != null ? lmsRes.getProgress() : BigDecimal.ZERO)
                        .score(lmsRes != null ? lmsRes.getScore() : null)
                        .enrolledAt(Instant.now())
                        .build();
                Enrollment persisted = enrollmentRepository.save(enrollment);
                enrollmentRepository.flush();
                return persisted;
            });
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    "Bạn đã ghi danh khóa học " + lmsCourseId + " này rồi (không được ghi danh trùng).",
                    HttpStatus.CONFLICT
            );
        }
        log.info("Lưu thành công ghi danh enrollmentId={} cho userId={}", saved.getId(), userId);

        String courseName = (verifiedMapping.getCourseName() != null && !verifiedMapping.getCourseName().isBlank())
                ? verifiedMapping.getCourseName()
                : lmsCourseId;

        if (notificationClient != null) {
            notificationClient.sendNotification(
                    userId,
                    "CANDIDATE",
                    "LEARNING_MILESTONE",
                    "Ghi danh khóa học thành công",
                    "Bạn đã ghi danh thành công khóa học \"" + courseName + "\" để bổ sung kỹ năng " + skillId + ".",
                    "/candidate/learning",
                    Map.of("kind", "COURSE_ENROLLED", "lmsCourseId", lmsCourseId, "skillId", skillId),
                    "course-enroll:" + saved.getId());
        }

        return toEnrollmentResponse(saved, courseName);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EnrollmentResponse> getMyEnrollments(UUID userId) {
        List<Enrollment> enrollments = enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId);
        if (enrollments.isEmpty()) {
            return Collections.emptyList();
        }

        List<SkillCourseMapping> mappings = skillCourseMappingRepository.findAll();
        Map<String, String> courseNames = mappings.stream()
                .collect(Collectors.toMap(
                        m -> m.getSkillId() + "_" + m.getLmsCourseId(),
                        SkillCourseMapping::getCourseName,
                        (a, b) -> a
                ));

        return enrollments.stream()
                .map(enr -> {
                    String name = courseNames.getOrDefault(enr.getSkillId() + "_" + enr.getLmsCourseId(), enr.getLmsCourseId());
                    return toEnrollmentResponse(enr, name);
                })
                .toList();
    }

    @Override
    public RefreshEnrollmentsResponse refreshEnrollments(UUID userId, String authHeader) {
        log.info("Bắt đầu làm mới tiến độ học tập từ LMS cho userId={}", userId);

        List<Enrollment> initialEnrollments = enrollmentRepository.findByUserId(userId);
        if (initialEnrollments.isEmpty()) {
            return RefreshEnrollmentsResponse.builder()
                    .totalUpdated(0)
                    .completedCoursesCount(0)
                    .enrollments(Collections.emptyList())
                    .build();
        }

        // Tra cứu lmsUserId và dữ liệu LMS NGOÀI DB transaction
        String lmsStudentId = resolveLmsStudentId(userId);
        List<LmsEnrollmentDto> lmsList = lmsClient.getStudentEnrollments(lmsStudentId);
        if ((lmsList == null || lmsList.isEmpty()) && !userId.toString().equals(lmsStudentId)) {
            lmsList = lmsClient.getStudentEnrollments(userId.toString());
        }
        if (lmsList == null) {
            lmsList = Collections.emptyList();
        }

        Map<String, LmsEnrollmentDto> lmsMap = lmsList.stream()
                .filter(e -> e != null && (e.getCourseId() != null || e.getLmsCourseId() != null))
                .collect(Collectors.toMap(
                        e -> e.getCourseId() != null ? e.getCourseId() : e.getLmsCourseId(),
                        Function.identity(),
                        (a, b) -> a
                ));

        record SyncPendingItem(Enrollment enrollment, short scoreVal, boolean newlyCompleted) {}
        record RefreshPhaseResult(int updatedCount, int completedCount, List<SyncPendingItem> pendingSyncs) {}

        // Pha 1: Khóa bi quan ghi nhận cập nhật progress/status trong transaction ngắn
        RefreshPhaseResult phase1 = executeInTx(() -> {
            List<Enrollment> lockedEnrollments = transactionTemplate != null
                    ? enrollmentRepository.findByUserIdForUpdate(userId)
                    : enrollmentRepository.findByUserId(userId);
            if (lockedEnrollments == null || lockedEnrollments.isEmpty()) {
                return new RefreshPhaseResult(0, 0, List.of());
            }

            int updatedCount = 0;
            int completedCount = 0;
            List<SyncPendingItem> pendingSyncs = new ArrayList<>();

            for (Enrollment enr : lockedEnrollments) {
                LmsEnrollmentDto lmsDto = lmsMap.get(enr.getLmsCourseId());
                boolean changed = false;
                boolean newlyCompleted = false;
                boolean needsSkillSync = false;

                if (lmsDto != null) {
                    if (lmsDto.getProgress() != null && !lmsDto.getProgress().equals(enr.getProgress())) {
                        enr.setProgress(lmsDto.getProgress());
                        changed = true;
                    }
                    if (lmsDto.getScore() != null && !lmsDto.getScore().equals(enr.getScore())) {
                        enr.setScore(lmsDto.getScore());
                        changed = true;
                    }

                    String remoteStatus = lmsDto.getStatus() != null ? lmsDto.getStatus().trim().toUpperCase() : "";
                    if ("COMPLETED".equals(remoteStatus)) {
                        if (enr.getStatus() != EnrollmentStatus.COMPLETED) {
                            enr.setStatus(EnrollmentStatus.COMPLETED);
                            if (enr.getCompletedAt() == null) {
                                enr.setCompletedAt(Instant.now());
                            }
                            enr.setSkillSynced(false);
                            changed = true;
                            newlyCompleted = true;
                            completedCount++;
                            needsSkillSync = true;
                        }
                    } else if ("FAILED".equals(remoteStatus)) {
                        if (enr.getStatus() != EnrollmentStatus.COMPLETED && enr.getStatus() != EnrollmentStatus.FAILED) {
                            enr.setStatus(EnrollmentStatus.FAILED);
                            changed = true;
                        }
                    } else if ("IN_PROGRESS".equals(remoteStatus)) {
                        if (enr.getStatus() == EnrollmentStatus.ENROLLED) {
                            enr.setStatus(EnrollmentStatus.IN_PROGRESS);
                            changed = true;
                        }
                    }
                }
                if (!needsSkillSync && enr.getStatus() == EnrollmentStatus.COMPLETED && !enr.isSkillSynced()) {
                    needsSkillSync = true;
                }

                if (needsSkillSync) {
                    BigDecimal effectiveScore = (lmsDto != null && lmsDto.getScore() != null)
                            ? lmsDto.getScore()
                            : enr.getScore();
                    if (effectiveScore == null) {
                        log.warn("Khóa học lmsCourseId={} của userId={} ở trạng thái COMPLETED nhưng chưa có điểm LMS — bỏ qua đồng bộ kỹ năng mặc định",
                                enr.getLmsCourseId(), userId);
                    } else {
                        pendingSyncs.add(new SyncPendingItem(enr, effectiveScore.shortValue(), newlyCompleted));
                    }
                }

                if (changed) {
                    enrollmentRepository.save(enr);
                    updatedCount++;
                }
            }
            return new RefreshPhaseResult(updatedCount, completedCount, pendingSyncs);
        });

        int updatedCount = phase1.updatedCount();
        int completedCount = phase1.completedCount();

        // Pha 2: Đồng bộ kỹ năng sang assessment-service NGOÀI transaction và đánh dấu skillSynced atomic
        for (SyncPendingItem pending : phase1.pendingSyncs()) {
            Enrollment enr = pending.enrollment();
            short scoreVal = pending.scoreVal();
            boolean allSynced = syncCompletedCourseSkills(userId, enr, scoreVal);
            boolean wonSync = false;
            if (allSynced && !enr.isSkillSynced()) {
                if (transactionTemplate != null) {
                    int rows = executeInTx(() -> enrollmentRepository.markSkillSyncedIfPending(enr.getId()));
                    wonSync = rows > 0;
                    enr.setSkillSynced(true);
                } else {
                    enr.setSkillSynced(true);
                    enrollmentRepository.save(enr);
                    wonSync = true;
                }
                if (wonSync) {
                    updatedCount++;
                }
            }

            if (pending.newlyCompleted() || wonSync) {
                String courseName = skillCourseMappingRepository.findBySkillIdAndLmsCourseId(enr.getSkillId(), enr.getLmsCourseId())
                        .map(SkillCourseMapping::getCourseName)
                        .orElse(enr.getLmsCourseId());
                if (notificationClient != null) {
                    notificationClient.sendNotification(
                            userId,
                            "CANDIDATE",
                            "LMS_SYNC",
                            "Chúc mừng! Bạn đã hoàn thành khóa học",
                            "Bạn đã hoàn thành khóa học \"" + courseName + "\" với điểm " + scoreVal
                                    + "/100. Hệ thống đã cập nhật bằng chứng và điểm kỹ năng trên hồ sơ của bạn.",
                            "/candidate/learning",
                            Map.of(
                                    "kind", "COURSE_COMPLETED",
                                    "lmsCourseId", enr.getLmsCourseId(),
                                    "skillId", enr.getSkillId(),
                                    "score", String.valueOf(scoreVal)),
                            "lms-course-completed:" + userId + ":" + enr.getLmsCourseId());
                }
                updateLearningPathStepToDone(userId, enr.getLmsCourseId(), enr.getSkillId(), enr.getCompletedAt());
            }
        }

        log.info("Làm mới hoàn tất: updatedCount={}, completedCount={}", updatedCount, completedCount);
        List<EnrollmentResponse> myEnrs = getMyEnrollments(userId);

        return RefreshEnrollmentsResponse.builder()
                .totalUpdated(updatedCount)
                .completedCoursesCount(completedCount)
                .enrollments(myEnrs)
                .build();
    }

    private boolean syncCompletedCourseSkills(UUID userId, Enrollment enr, short scoreVal) {
        Map<String, String> skillToCourseName = new java.util.LinkedHashMap<>();
        var primaryMapping = skillCourseMappingRepository
                .findBySkillIdAndLmsCourseId(enr.getSkillId(), enr.getLmsCourseId());
        if (primaryMapping.isPresent()) {
            SkillCourseMapping mapping = primaryMapping.get();
            String primaryCourseName = (mapping.getCourseName() != null && !mapping.getCourseName().isBlank())
                    ? mapping.getCourseName()
                    : enr.getLmsCourseId();
            skillToCourseName.put(enr.getSkillId(), primaryCourseName);
        }

        List<SkillCourseMapping> allCourseMappings = skillCourseMappingRepository.findByLmsCourseId(enr.getLmsCourseId());
        if (allCourseMappings != null) {
            for (SkillCourseMapping m : allCourseMappings) {
                if (m.getSkillId() != null && !m.getSkillId().isBlank()) {
                    String mappedName = (m.getCourseName() != null && !m.getCourseName().isBlank())
                            ? m.getCourseName()
                            : enr.getLmsCourseId();
                    skillToCourseName.putIfAbsent(m.getSkillId(), mappedName);
                }
            }
        }

        if (skillToCourseName.isEmpty()) {
            log.warn("Từ chối đồng bộ kỹ năng cho khóa {} (skillId={}) vì không tồn tại ánh xạ hợp lệ trong learning_db",
                    enr.getLmsCourseId(), enr.getSkillId());
            return false;
        }

        boolean allSynced = true;
        for (Map.Entry<String, String> entry : skillToCourseName.entrySet()) {
            boolean ok = profileServiceClient.syncLmsSkillEvidence(
                    userId, entry.getKey(), enr.getLmsCourseId(), entry.getValue(), scoreVal);
            if (!ok) {
                allSynced = false;
                log.warn("Đồng bộ kỹ năng {} cho khóa {} thất bại — sẽ tự động retry ở lần đồng bộ kế tiếp",
                        entry.getKey(), enr.getLmsCourseId());
            }
        }
        return allSynced;
    }

    private void updateLearningPathStepToDone(UUID userId, String lmsCourseId, String skillId, Instant completedAt) {
        try {
            UUID completedPathId = executeInTx(() -> {
                var pathOpt = learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
                if (pathOpt.isEmpty()) {
                    return null;
                }
                var path = pathOpt.get();
                List<LearningPathStep> matchedSteps = learningPathStepRepository
                        .findByLearningPathIdAndLmsCourseId(path.getId(), lmsCourseId);
                if (matchedSteps == null || matchedSteps.isEmpty()) {
                    learningPathStepRepository.findByLearningPathIdAndLmsCourseIdAndSkillId(path.getId(), lmsCourseId, skillId)
                            .ifPresent(step -> markStepDoneInTx(step, userId, completedAt));
                } else {
                    for (LearningPathStep step : matchedSteps) {
                        markStepDoneInTx(step, userId, completedAt);
                    }
                }
                boolean allDone = path.getSteps() != null && !path.getSteps().isEmpty()
                        && path.getSteps().stream().allMatch(s -> s.getStatus() == StepStatus.DONE);
                return allDone ? path.getId() : null;
            });

            if (completedPathId != null && notificationClient != null) {
                notificationClient.sendNotification(
                        userId,
                        "CANDIDATE",
                        "LEARNING_MILESTONE",
                        "Chúc mừng! Bạn đã hoàn thành 100% lộ trình học tập",
                        "Tất cả các bước trong lộ trình học tập mục tiêu của bạn đã hoàn thành. Hãy cập nhật hồ sơ và khám phá việc làm phù hợp!",
                        "/candidate/learning",
                        Map.of("kind", "LEARNING_PATH_COMPLETED", "pathId", String.valueOf(completedPathId)),
                        "learning-path-done:" + completedPathId);
            }
        } catch (Exception ex) {
            log.warn("Không thể cập nhật trạng thái bước học sang DONE cho userId={}: {}", userId, ex.getMessage());
        }
    }

    private void markStepDoneInTx(LearningPathStep step, UUID userId, Instant completedAt) {
        if (step.getStatus() != StepStatus.DONE) {
            step.setStatus(StepStatus.DONE);
            step.setDoneAt(completedAt != null ? completedAt : Instant.now());
            learningPathStepRepository.save(step);
            log.info("DT-03: Đã đánh dấu bước học trong lộ trình (order={}) sang DONE cho userId: {}", step.getStepOrder(), userId);
        }
    }

    private String resolveLmsStudentId(UUID userId) {
        if (authServiceClient != null) {
            return authServiceClient.resolveLmsUserId(userId).orElse(userId.toString());
        }
        return userId.toString();
    }

    private EnrollmentResponse toEnrollmentResponse(Enrollment enr, String courseName) {
        return EnrollmentResponse.builder()
                .id(enr.getId())
                .userId(enr.getUserId())
                .lmsCourseId(enr.getLmsCourseId())
                .courseName(courseName)
                .skillId(enr.getSkillId())
                .status(enr.getStatus())
                .progress(enr.getProgress())
                .score(enr.getScore())
                .enrolledAt(enr.getEnrolledAt())
                .completedAt(enr.getCompletedAt())
                .build();
    }
}
