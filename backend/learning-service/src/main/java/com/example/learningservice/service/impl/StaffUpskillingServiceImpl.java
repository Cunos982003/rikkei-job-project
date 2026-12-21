package com.example.learningservice.service.impl;

import com.example.learningservice.model.dto.response.PageData;
import com.example.learningservice.model.dto.response.staff.CandidateInfoDto;
import com.example.learningservice.model.dto.response.staff.EnrollmentProgressDto;
import com.example.learningservice.model.dto.response.staff.MissingSkillDto;
import com.example.learningservice.model.dto.response.staff.TopMissingSkillDto;
import com.example.learningservice.model.dto.response.staff.UpskillingCandidateDto;
import com.example.learningservice.model.dto.response.staff.UpskillingSummaryResponse;
import com.example.learningservice.model.entity.CandidateProfile;
import com.example.learningservice.model.entity.CandidateTarget;
import com.example.learningservice.model.entity.Enrollment;
import com.example.learningservice.model.entity.GapResult;
import com.example.learningservice.model.entity.SkillCourseMapping;
import com.example.learningservice.model.entity.TargetPosition;
import com.example.learningservice.repository.CandidateProfileRepository;
import com.example.learningservice.repository.CandidateTargetRepository;
import com.example.learningservice.repository.EnrollmentRepository;
import com.example.learningservice.repository.GapResultRepository;
import com.example.learningservice.repository.SkillCourseMappingRepository;
import com.example.learningservice.repository.TargetPositionRepository;
import com.example.learningservice.service.StaffUpskillingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffUpskillingServiceImpl implements StaffUpskillingService {

    private final CandidateProfileRepository candidateProfileRepository;
    private final CandidateTargetRepository candidateTargetRepository;
    private final TargetPositionRepository targetPositionRepository;
    private final GapResultRepository gapResultRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final SkillCourseMappingRepository skillCourseMappingRepository;

    private static final Map<String, String> STATIC_COURSE_NAMES = Map.ofEntries(
            Map.entry("CRS-01", "Lập trình Spring Boot nâng cao & Microservices"),
            Map.entry("CRS-02", "React 19 & Next.js Fullstack Architecture"),
            Map.entry("CRS-03", "Tối ưu hóa CSDL quan hệ PostgreSQL"),
            Map.entry("CRS-04", "DevOps cơ bản: Docker, CI/CD và Linux"),
            Map.entry("CRS-05", "Kiểm thử tự động & Chất lượng phần mềm"),
            Map.entry("CRS-06", "Phân tích dữ liệu với Python"),
            Map.entry("CRS-07", "Java Core & Cấu trúc dữ liệu giải thuật"),
            Map.entry("CRS-08", "Node.js & Express RESTful API"),
            Map.entry("CRS-09", "Lập trình Go cơ bản & Microservices"),
            Map.entry("CRS-10", "Hệ thống phân tán với Apache Kafka"),
            Map.entry("CRS-11", "HTML5/CSS3 & Web Responsive cơ bản"),
            Map.entry("CRS-12", "JavaScript ES6+ & TypeScript nền tảng"),
            Map.entry("CRS-13", "TypeScript nâng cao & Design Patterns"),
            Map.entry("CRS-14", "Lập trình Frontend với Vue.js 3"),
            Map.entry("CRS-15", "Kubernetes & Điều phối Container"),
            Map.entry("CRS-16", "Điện toán đám mây với AWS Solutions Architect"),
            Map.entry("CRS-17", "Quản trị CSDL MySQL nâng cao"),
            Map.entry("CRS-18", "CSDL NoSQL MongoDB & Redis Caching"),
            Map.entry("CRS-19", "Kỹ năng mềm & Giao tiếp trong dự án CNTT")
    );

    @Override
    public List<UpskillingCandidateDto> getUpskillingList(String courseName, String classCode, String status, String skillId, Integer page, Integer size) {
        List<UpskillingCandidateDto> allFiltered = getFilteredCandidates(courseName, classCode, status, skillId);

        if (page == null || size == null || size <= 0) {
            return allFiltered;
        }

        int total = allFiltered.size();
        int safePage = Math.max(0, page);
        long offset = (long) safePage * size;
        int fromIndex = (int) Math.min(offset, total);
        int toIndex = (int) Math.min((long) fromIndex + size, total);

        return new ArrayList<>(allFiltered.subList(fromIndex, toIndex));
    }

    @Override
    public long countUpskillingList(String courseName, String classCode, String status, String skillId) {
        return getFilteredCandidates(courseName, classCode, status, skillId).size();
    }

    @Override
    public PageData<UpskillingCandidateDto> getUpskillingPage(String courseName, String classCode, String status, String skillId, Integer page, Integer size) {
        int safePage = page != null ? Math.max(0, page) : 0;
        int safeSize = size != null ? Math.min(Math.max(size, 1), 100) : 10;

        boolean hasStatusFilter = StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status.trim());
        boolean hasSkillFilter = StringUtils.hasText(skillId);
        if (!hasStatusFilter && !hasSkillFilter) {
            String cleanClass = StringUtils.hasText(classCode) ? classCode.trim() : null;
            String cleanCourse = StringUtils.hasText(courseName) ? courseName.trim() : null;
            Page<CandidateProfile> dbPage = candidateProfileRepository.findFilteredPage(
                    cleanClass,
                    cleanCourse,
                    PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.asc("fullName").nullsLast())));
            if (dbPage != null) {
                List<UpskillingCandidateDto> items = buildCandidateDtos(dbPage.getContent(), null, null);
                return PageData.of(items, dbPage.getNumber(), dbPage.getSize(), dbPage.getTotalElements());
            }
        }

        List<UpskillingCandidateDto> allFiltered = getFilteredCandidates(courseName, classCode, status, skillId);
        int total = allFiltered.size();
        long offset = (long) safePage * safeSize;
        int fromIndex = (int) Math.min(offset, total);
        int toIndex = (int) Math.min((long) fromIndex + safeSize, total);
        List<UpskillingCandidateDto> slice = new ArrayList<>(allFiltered.subList(fromIndex, toIndex));
        return PageData.of(slice, safePage, safeSize, total);
    }

    private List<UpskillingCandidateDto> getFilteredCandidates(String courseName, String classCode, String status, String skillId) {
        boolean hasClassCode = StringUtils.hasText(classCode);
        boolean hasCourseName = StringUtils.hasText(courseName);

        List<CandidateProfile> profiles;
        if (hasClassCode && hasCourseName) {
            profiles = candidateProfileRepository.findByClassCodeAndCourseNameContainingIgnoreCase(classCode.trim(), courseName.trim());
        } else if (hasClassCode) {
            profiles = candidateProfileRepository.findByClassCode(classCode.trim());
        } else if (hasCourseName) {
            profiles = candidateProfileRepository.findByCourseNameContainingIgnoreCase(courseName.trim());
        } else {
            profiles = candidateProfileRepository.findAll();
        }

        List<UpskillingCandidateDto> result = buildCandidateDtos(profiles, status, skillId);
        result.sort(Comparator.comparing(
                dto -> dto.getCandidate() != null ? dto.getCandidate().getFullName() : null,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return result;
    }

    private List<UpskillingCandidateDto> buildCandidateDtos(List<CandidateProfile> profiles, String status, String skillId) {
        if (profiles == null || profiles.isEmpty()) {
            return List.of();
        }

        List<UUID> userIds = profiles.stream().map(CandidateProfile::getUserId).toList();

        Map<UUID, CandidateTarget> targetByUser = candidateTargetRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(CandidateTarget::getUserId, Function.identity(), (a, b) -> a));

        Map<UUID, String> positionNameById = targetPositionRepository.findAll().stream()
                .collect(Collectors.toMap(TargetPosition::getId, TargetPosition::getName, (a, b) -> a));

        Map<UUID, List<GapResult>> gapsByUser = gapResultRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.groupingBy(GapResult::getUserId));

        Map<UUID, List<Enrollment>> enrollmentsByUser = enrollmentRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.groupingBy(Enrollment::getUserId));

        Map<String, String> courseNames = new HashMap<>(STATIC_COURSE_NAMES);
        skillCourseMappingRepository.findAll().forEach(m -> {
            if (StringUtils.hasText(m.getLmsCourseId()) && StringUtils.hasText(m.getCourseName())) {
                courseNames.putIfAbsent(m.getLmsCourseId(), m.getCourseName());
            }
        });

        List<UpskillingCandidateDto> result = new ArrayList<>();

        for (CandidateProfile profile : profiles) {
            UUID uid = profile.getUserId();
            CandidateTarget target = targetByUser.get(uid);
            String currentTargetId = resolveTargetId(target);

            // 1. Missing skills (lọc theo targetId hiện tại để tránh sót gap_results cũ)
            List<GapResult> rawUserGaps = gapsByUser.getOrDefault(uid, List.of());
            List<GapResult> userGaps = currentTargetId != null
                    ? rawUserGaps.stream().filter(g -> currentTargetId.equals(g.getTargetId())).toList()
                    : rawUserGaps;
            List<MissingSkillDto> missingSkills = userGaps.stream()
                    .filter(g -> g.getGap() != null && g.getGap() > 0)
                    .map(g -> MissingSkillDto.builder()
                            .skillId(g.getSkillId())
                            .skillName(g.getSkillName())
                            .required(g.getRequired())
                            .current(g.getCurrent())
                            .gap(g.getGap())
                            .priority(g.getPriority() != null ? g.getPriority().name() : "MEDIUM")
                            .build())
                    .toList();

            // Lọc theo skillId nếu có
            if (StringUtils.hasText(skillId)) {
                String targetSkill = skillId.trim().toUpperCase();
                boolean matchesSkill = missingSkills.stream()
                        .anyMatch(s -> s.getSkillId() != null && s.getSkillId().equalsIgnoreCase(targetSkill));
                if (!matchesSkill) {
                    continue;
                }
            }

            // 2. Enrollments
            List<Enrollment> userEnrollments = enrollmentsByUser.getOrDefault(uid, List.of());
            List<EnrollmentProgressDto> enrollmentDtos = userEnrollments.stream()
                    .map(e -> EnrollmentProgressDto.builder()
                            .course(courseNames.getOrDefault(e.getLmsCourseId(), "Khóa học " + e.getLmsCourseId()))
                            .progress(e.getProgress() != null ? e.getProgress() : BigDecimal.ZERO)
                            .score(e.getScore())
                            .status(e.getStatus() != null ? e.getStatus().name() : "ENROLLED")
                            .build())
                    .toList();

            // 3. Trạng thái học tập của ứng viên
            boolean hasTarget = target != null;
            String candidateStatus = determineCandidateStatus(userEnrollments, missingSkills, hasTarget);

            // Lọc theo status nếu có
            if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status.trim())) {
                String filterStatus = status.trim().toUpperCase();
                boolean matchesStatus = candidateStatus.equalsIgnoreCase(filterStatus) ||
                        userEnrollments.stream().anyMatch(e -> e.getStatus() != null && e.getStatus().name().equalsIgnoreCase(filterStatus));
                if (!matchesStatus) {
                    continue;
                }
            }

            // 4. Target title
            String targetTitle = "Chưa thiết lập";
            if (target != null) {
                if (target.getPositionId() != null && positionNameById.containsKey(target.getPositionId())) {
                    targetTitle = positionNameById.get(target.getPositionId());
                } else if (StringUtils.hasText(target.getJobId())) {
                    targetTitle = "Vị trí tuyển dụng #" + target.getJobId();
                }
            } else if (StringUtils.hasText(profile.getCourseName())) {
                targetTitle = profile.getCourseName();
            }

            // 5. Tỷ lệ sẵn sàng readiness (%)
            Double readiness = calculateReadiness(userGaps, userEnrollments, hasTarget);

            // 6. Build DTO
            UpskillingCandidateDto dto = UpskillingCandidateDto.builder()
                    .candidate(CandidateInfoDto.builder()
                            .userId(profile.getUserId())
                            .fullName(profile.getFullName())
                            .email(profile.getEmail())
                            .phone(profile.getPhone())
                            .build())
                    .classCode(profile.getClassCode())
                    .courseName(profile.getCourseName())
                    .target(targetTitle)
                    .missingSkills(missingSkills)
                    .enrollments(enrollmentDtos)
                    .readiness(readiness)
                    .status(candidateStatus)
                    .build();

            result.add(dto);
        }

        return result;
    }

    private static String resolveTargetId(CandidateTarget target) {
        if (target == null) {
            return null;
        }
        if (target.getPositionId() != null) {
            return target.getPositionId().toString();
        }
        return StringUtils.hasText(target.getJobId()) ? target.getJobId().trim() : null;
    }

    private String determineCandidateStatus(List<Enrollment> enrollments, List<MissingSkillDto> missingSkills, boolean hasTarget) {
        if (enrollments != null && !enrollments.isEmpty()) {
            boolean allCompleted = enrollments.stream().allMatch(e -> "COMPLETED".equals(e.getStatus() != null ? e.getStatus().name() : ""));
            if (allCompleted) {
                return "COMPLETED";
            }
            boolean anyInProgress = enrollments.stream().anyMatch(e -> "IN_PROGRESS".equals(e.getStatus() != null ? e.getStatus().name() : ""));
            if (anyInProgress) {
                return "IN_PROGRESS";
            }
            boolean anyEnrolled = enrollments.stream().anyMatch(e -> "ENROLLED".equals(e.getStatus() != null ? e.getStatus().name() : ""));
            if (anyEnrolled) {
                return "ENROLLED";
            }
            boolean anyFailed = enrollments.stream().anyMatch(e -> "FAILED".equals(e.getStatus() != null ? e.getStatus().name() : ""));
            if (anyFailed) {
                return "FAILED";
            }
            return "IN_PROGRESS";
        }

        if (hasTarget && (missingSkills == null || missingSkills.isEmpty())) {
            return "COMPLETED";
        }
        return "NOT_STARTED";
    }

    private Double calculateReadiness(List<GapResult> gaps, List<Enrollment> enrollments, boolean hasTarget) {
        int totalSkills = gaps.size();
        if (totalSkills == 0 && !hasTarget) {
            if (enrollments != null && !enrollments.isEmpty()) {
                double avgProgress = enrollments.stream()
                        .mapToDouble(e -> e.getProgress() != null ? e.getProgress().doubleValue() : 0.0)
                        .average()
                        .orElse(0.0);
                return Math.min(100.0, Math.max(0.0, Math.round(avgProgress * 10.0) / 10.0));
            }
            return 0.0;
        }

        double baseScore;
        if (totalSkills > 0) {
            double totalRatio = 0.0;
            for (GapResult g : gaps) {
                int req = g.getRequired() != null ? g.getRequired() : 0;
                int cur = g.getCurrent() != null ? g.getCurrent() : 0;
                if (req <= 0) {
                    totalRatio += 1.0;
                } else {
                    totalRatio += Math.min(1.0, Math.max(0.0, (double) cur / req));
                }
            }
            baseScore = (totalRatio / totalSkills) * 100.0;
        } else {
            baseScore = 100.0;
        }

        if (enrollments != null && !enrollments.isEmpty()) {
            double avgProgress = enrollments.stream()
                    .mapToDouble(e -> e.getProgress() != null ? e.getProgress().doubleValue() : 0.0)
                    .average()
                    .orElse(0.0);
            double weighted = (baseScore * 0.5) + (avgProgress * 0.5);
            return Math.min(100.0, Math.max(0.0, Math.round(weighted * 10.0) / 10.0));
        }

        return Math.min(100.0, Math.max(0.0, Math.round(baseScore * 10.0) / 10.0));
    }

    @Override
    public UpskillingSummaryResponse getUpskillingSummary() {
        long profileCount = candidateProfileRepository.count();
        List<Object[]> statusRows = enrollmentRepository.findUserIdAndStatusSummary();

        Map<UUID, List<String>> statusesByUser = new HashMap<>();
        if (statusRows != null) {
            for (Object[] row : statusRows) {
                if (row != null && row.length >= 2 && row[0] instanceof UUID uid && row[1] != null) {
                    statusesByUser.computeIfAbsent(uid, ignored -> new ArrayList<>()).add(row[1].toString());
                }
            }
        }

        long inProgressCount = 0;
        long completedCount = 0;

        for (List<String> userStatuses : statusesByUser.values()) {
            if (userStatuses.isEmpty()) {
                continue;
            }
            boolean allDone = userStatuses.stream().allMatch("COMPLETED"::equals);
            if (allDone) {
                completedCount++;
            } else {
                boolean activeLearning = userStatuses.stream()
                        .anyMatch(s -> "IN_PROGRESS".equals(s) || "ENROLLED".equals(s));
                if (activeLearning) {
                    inProgressCount++;
                }
            }
        }

        List<Object[]> rawTopSkills = gapResultRepository.findTopMissingSkills();
        long totalProfiles = profileCount <= 0 ? 1 : profileCount;

        List<TopMissingSkillDto> topMissingSkills = rawTopSkills.stream()
                .limit(5)
                .map(row -> {
                    String skillId = (String) row[0];
                    String skillName = (String) row[1];
                    Long missingCount = (Long) row[2];
                    double percentage = Math.round(((double) missingCount / totalProfiles) * 1000.0) / 10.0;
                    return TopMissingSkillDto.builder()
                            .skillId(skillId)
                            .skillName(skillName)
                            .missingCount(missingCount)
                            .percentage(percentage)
                            .build();
                })
                .toList();

        return UpskillingSummaryResponse.builder()
                .inProgressCount(inProgressCount)
                .completedCount(completedCount)
                .topMissingSkills(topMissingSkills)
                .build();
    }
}
