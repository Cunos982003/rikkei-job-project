package com.example.recruitment_service.service;

import com.example.recruitment_service.config.AsyncContextSupport;
import com.example.recruitment_service.entity.InternshipBatch;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.RecruitmentAuditClient;
import com.example.recruitment_service.integration.UpstreamResilienceSupport;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.InternshipBatchRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@Service
public class InternshipPlacementService {

    private static final Logger log = LoggerFactory.getLogger(InternshipPlacementService.class);

    private static final Map<String, String> KNOWN_UUID_TO_STUDENT = Map.of(
            "ed854c07-f3eb-48f1-a186-4e7135f54645", "std-001",
            "797c5663-386b-4e96-9112-6d3e414b4449", "std-002",
            "4a09b051-d7ab-40a5-8322-963ec9ebdbd7", "std-003"
    );

    private final InternshipPlacementRepository placementRepository;
    private final RecruitmentRepository recruitmentRepository;
    private final PmBatchClient pmBatchClient;
    private final UserClient userClient;
    private final RestClient jobRestClient;
    private final RestClient profileRestClient;
    private final String internalServiceToken;
    private CandidateInternshipEligibilityService eligibilityService;
    private NotificationClient notificationClient;
    private AuthHrClient authHrClient;
    private RecruitmentAuditClient recruitmentAuditClient;
    private TransactionTemplate txTemplate;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("recruitmentAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    private void runAsync(Runnable task) {
        AsyncContextSupport.execute(asyncExecutor, task);
    }

    private record PlacementNotificationSnapshot(
            UUID placementId,
            UUID userId,
            UUID mentorId,
            String batchId,
            UUID companyId,
            String candidateEmail,
            String eventType) {}

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.txTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (txTemplate != null) {
            return txTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEligibilityService(CandidateInternshipEligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setAuthHrClient(AuthHrClient authHrClient) {
        this.authHrClient = authHrClient;
    }

    @Autowired(required = false)
    public void setRecruitmentAuditClient(RecruitmentAuditClient recruitmentAuditClient) {
        this.recruitmentAuditClient = recruitmentAuditClient;
    }

    @Autowired(required = false)
    private InternshipBatchRepository internshipBatchRepository;

    @Autowired(required = false)
    private com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository statusHistoryRepository;

    @Autowired(required = false)
    private com.example.recruitment_service.integration.JobServiceClient jobServiceClient;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    public InternshipPlacementService(
            InternshipPlacementRepository placementRepository,
            RecruitmentRepository recruitmentRepository,
            PmBatchClient pmBatchClient,
            UserClient userClient,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl,
            @Value("${app.integrations.profile-service-url:http://localhost:8082}") String profileServiceUrl,
            @Value("${app.integrations.internal-service-token:}") String internalServiceToken) {
        this.placementRepository = placementRepository;
        this.recruitmentRepository = recruitmentRepository;
        this.pmBatchClient = pmBatchClient;
        this.userClient = userClient;
        this.jobRestClient = createRestClient(jobServiceUrl);
        this.profileRestClient = createRestClient(profileServiceUrl);
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    private static RestClient createRestClient(String baseUrl) {
        String resolved = StringUtils.hasText(baseUrl) ? baseUrl.trim().replaceAll("/+$", "") : "";
        return UpstreamResilienceSupport.defaultRestClientBuilder(3000, 8000)
                .baseUrl(resolved)
                .build();
    }

    public List<PmBatchClient.BatchItem> getAvailableBatches() {
        return pmBatchClient.listBatches();
    }

    @Transactional(readOnly = true)
    public List<InternshipDemandDto> getInternshipDemands() {
        List<JobDemandItem> jobs = fetchApprovedInternshipDemands();
        if (jobs.isEmpty()) {
            return List.of();
        }
        List<UUID> jobIds = jobs.stream().map(JobDemandItem::jobId).toList();
        List<Recruitment> hiredList = recruitmentRepository.findByJobIdsAndStatus(jobIds, RecruitmentStatus.HIRED);
        List<InternshipPlacement> activePlacements = placementRepository.findByJobIdInAndStatus(
                jobIds, InternshipPlacement.Status.PLACED);

        Map<String, InternshipPlacement> placedByJobUser = new HashMap<>();
        for (InternshipPlacement p : activePlacements) {
            placedByJobUser.put(p.getJobId() + "|" + p.getUserId(), p);
        }

        Set<UUID> allUserIds = new HashSet<>();
        for (Recruitment r : hiredList) {
            if (r.getUser_id() != null) allUserIds.add(r.getUser_id());
        }
        for (InternshipPlacement p : activePlacements) {
            if (p.getUserId() != null) allUserIds.add(p.getUserId());
        }
        Map<UUID, String> userNames = allUserIds.isEmpty() ? Map.of() : userClient.getUserNamesByIds(allUserIds);

        Map<UUID, List<Recruitment>> hiredByJob = hiredList.stream()
                .collect(Collectors.groupingBy(Recruitment::getJob_id));
        Map<UUID, List<InternshipPlacement>> placedByJob = activePlacements.stream()
                .collect(Collectors.groupingBy(InternshipPlacement::getJobId));

        List<InternshipDemandDto> result = new ArrayList<>();
        for (JobDemandItem job : jobs) {
            List<Recruitment> jobHired = hiredByJob.getOrDefault(job.jobId(), List.of());
            List<HiredCandidateItem> pending = new ArrayList<>();
            Map<UUID, String> emailByUser = new HashMap<>();
            for (Recruitment r : jobHired) {
                if (r.getUser_id() != null && StringUtils.hasText(r.getCandidate_email())) {
                    emailByUser.put(r.getUser_id(), r.getCandidate_email());
                }
                if (!placedByJobUser.containsKey(job.jobId() + "|" + r.getUser_id())) {
                    String fetchedName = userNames.get(r.getUser_id());
                    String name = (StringUtils.hasText(fetchedName) && !"Không có tên".equalsIgnoreCase(fetchedName.trim()))
                            ? fetchedName
                            : (StringUtils.hasText(r.getCandidate_email()) ? r.getCandidate_email() : "Ứng viên");
                    pending.add(new HiredCandidateItem(
                            r.getId(),
                            r.getUser_id(),
                            name,
                            r.getCandidate_email(),
                            r.getUpdated_at()));
                }
            }

            List<PlacedCandidateItem> placed = new ArrayList<>();
            for (InternshipPlacement p : placedByJob.getOrDefault(job.jobId(), List.of())) {
                String fetchedName = userNames.get(p.getUserId());
                String email = emailByUser.get(p.getUserId());
                String name = (StringUtils.hasText(fetchedName) && !"Không có tên".equalsIgnoreCase(fetchedName.trim()))
                        ? fetchedName
                        : (StringUtils.hasText(email) ? email : "Ứng viên");
                placed.add(new PlacedCandidateItem(
                        p.getId(),
                        p.getApplicationId(),
                        p.getUserId(),
                        name,
                        emailByUser.get(p.getUserId()),
                        p.getBatchId(),
                        p.getPlacedAt()));
            }

            result.add(new InternshipDemandDto(
                    job.jobId(),
                    job.title(),
                    job.companyId(),
                    job.companyName(),
                    job.preferredBatch(),
                    job.durationWeeks(),
                    job.quantity(),
                    job.deadline(),
                    pending.size(),
                    pending,
                    placed));
        }
        return result;
    }

    public PlacementResponse placeIntern(PlaceInternRequest request, UUID actorId) {
        if (request == null || request.jobId() == null || request.userId() == null
                || !StringUtils.hasText(request.batchId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thiếu thông tin jobId, userId hoặc batchId");
        }
        String batchId = request.batchId().trim();

        Recruitment recruitment = recruitmentRepository
                .findByJobIdAndUserIdAndStatus(request.jobId(), request.userId(), RecruitmentStatus.HIRED)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "Ứng viên chưa có đơn HIRED cho tin tuyển dụng này"));

        if (placementRepository.existsByJobIdAndUserIdAndStatus(
                request.jobId(), request.userId(), InternshipPlacement.Status.PLACED)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Ứng viên đã được ghép vào đợt thực tập cho tin tuyển dụng này");
        }
        if (eligibilityService != null
                && !eligibilityService.isEligibleForInternship(request.userId(), request.jobId())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Ứng viên đã có vị trí thực tập đang hoạt động ở tin tuyển dụng hoặc đợt khác",
                    "ACTIVE_INTERNSHIP_EXISTS");
        }

        String lmsUserId = resolveLmsUserId(request.userId(), recruitment.getCandidate_email());
        // Call mock lms-pm BEFORE saving; throws ApiException on failure so DB is not modified
        pmBatchClient.addBatchMember(batchId, lmsUserId);

        InternshipPlacement saved = runInTx(() -> {
            InternshipPlacement placement = new InternshipPlacement();
            placement.setJobId(request.jobId());
            placement.setUserId(request.userId());
            placement.setApplicationId(recruitment.getId());
            placement.setBatchId(batchId);
            placement.setStatus(InternshipPlacement.Status.PLACED);
            placement.setPlacedBy(actorId);
            placement.setPlacedAt(Instant.now());
            try {
                return placementRepository.save(placement);
            } catch (DataIntegrityViolationException ex) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Ứng viên đã có vị trí thực tập đang hoạt động",
                        "ACTIVE_INTERNSHIP_EXISTS");
            }
        });

        PlacementNotificationSnapshot snapshot = toPlacementNotificationSnapshot(saved, recruitment, "PLACED");
        runAsync(() -> notifyPlacementLifecycle(snapshot));
        return PlacementResponse.from(saved, lmsUserId);
    }

    @Transactional
    public PlacementResponse cancelPlacement(UUID placementId, UUID actorId) {
        InternshipPlacement placement = placementRepository.findById(placementId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy bản ghi ghép thực tập"));
        if ("PRIVATE_JD_ENROLL".equalsIgnoreCase(placement.getSource())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Bản ghi thuộc JD thực tập nội bộ không thể hủy ghép thủ công. Vui lòng xử lý qua luồng Khiếu nại học viên vi phạm.");
        }
        if (placement.getStatus() == InternshipPlacement.Status.CANCELLED) {
            return PlacementResponse.from(placement, null);
        }
        placement.setStatus(InternshipPlacement.Status.CANCELLED);
        placement.setCancelledBy(actorId);
        placement.setCancelledAt(Instant.now());
        InternshipPlacement saved = placementRepository.save(placement);
        Recruitment recruitment = saved.getApplicationId() != null
                ? recruitmentRepository.findById(saved.getApplicationId()).orElse(null)
                : null;
        PlacementNotificationSnapshot snapshot = toPlacementNotificationSnapshot(saved, recruitment, "CANCELLED");
        UUID savedId = saved.getId();
        String savedBatchId = String.valueOf(saved.getBatchId());
        String savedUserId = String.valueOf(saved.getUserId());
        runAfterCommit(() -> runAsync(() -> {
            notifyPlacementLifecycle(snapshot);
            if (recruitmentAuditClient != null) {
                recruitmentAuditClient.recordEvent(
                        "STAFF",
                        actorId,
                        "STAFF_CANCEL_INTERNSHIP_PLACEMENT",
                        "INTERNSHIP_PLACEMENT",
                        savedId,
                        Map.of("batchId", savedBatchId,
                                "userId", savedUserId,
                                "summary", "Hủy ghép thực tập IOC đợt " + savedBatchId));
            }
        }));
        return PlacementResponse.from(saved, null);
    }

    @Transactional
    public PlacementResponse completePlacement(UUID placementId, UUID actorId) {
        InternshipPlacement placement = placementRepository.findById(placementId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy bản ghi ghép thực tập"));
        if (placement.getStatus() == InternshipPlacement.Status.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "Không thể hoàn thành bản ghi thực tập đã bị hủy");
        }
        if (placement.getStatus() == InternshipPlacement.Status.COMPLETED) {
            return PlacementResponse.from(placement, null);
        }
        placement.setStatus(InternshipPlacement.Status.COMPLETED);
        placement.setCompletedBy(actorId);
        placement.setCompletedAt(Instant.now());
        InternshipPlacement saved = placementRepository.save(placement);
        Recruitment recruitment = saved.getApplicationId() != null
                ? recruitmentRepository.findById(saved.getApplicationId()).orElse(null)
                : null;
        notifyJobAndProfileReleaseAfterCommit(
                saved.getJobId(),
                saved.getBatchId(),
                saved.getUserId() != null ? List.of(saved.getUserId()) : List.of(),
                "COMPLETED",
                actorId,
                "Hoàn thành thực tập IOC đợt " + saved.getBatchId());
        PlacementNotificationSnapshot snapshot = toPlacementNotificationSnapshot(saved, recruitment, "COMPLETED");
        UUID savedId = saved.getId();
        String savedBatchId = String.valueOf(saved.getBatchId());
        String savedUserId = String.valueOf(saved.getUserId());
        runAfterCommit(() -> runAsync(() -> {
            notifyPlacementLifecycle(snapshot);
            if (recruitmentAuditClient != null) {
                recruitmentAuditClient.recordEvent(
                        "STAFF",
                        actorId,
                        "STAFF_COMPLETE_INTERNSHIP_PLACEMENT",
                        "INTERNSHIP_PLACEMENT",
                        savedId,
                        Map.of("batchId", savedBatchId,
                                "userId", savedUserId,
                                "summary", "Hoàn thành thực tập IOC đợt " + savedBatchId));
            }
        }));
        return PlacementResponse.from(saved, null);
    }

    private PlacementNotificationSnapshot toPlacementNotificationSnapshot(
            InternshipPlacement placement, Recruitment recruitment, String eventType) {
        if (placement == null) {
            return null;
        }
        return new PlacementNotificationSnapshot(
                placement.getId(),
                placement.getUserId(),
                placement.getMentorId(),
                placement.getBatchId(),
                recruitment != null ? recruitment.getCompany_id() : null,
                recruitment != null ? recruitment.getCandidate_email() : null,
                eventType);
    }

    private void notifyPlacementLifecycle(InternshipPlacement placement, Recruitment recruitment, String eventType) {
        notifyPlacementLifecycle(toPlacementNotificationSnapshot(placement, recruitment, eventType));
    }

    private void notifyPlacementLifecycle(PlacementNotificationSnapshot snapshot) {
        if (notificationClient == null || snapshot == null) return;
        try {
            String eventType = snapshot.eventType();
            String batchId = StringUtils.hasText(snapshot.batchId()) ? snapshot.batchId() : "IOC";
            Map<String, String> meta = Map.of(
                    "kind", "INTERNSHIP_PLACEMENT_" + eventType,
                    "placementId", String.valueOf(snapshot.placementId()),
                    "batchId", batchId);
            String candTitle = switch (eventType) {
                case "PLACED" -> "Bạn đã được ghép vào đợt thực tập IOC";
                case "COMPLETED" -> "Chúc mừng bạn đã hoàn thành đợt thực tập IOC";
                default -> "Bản ghi ghép đợt thực tập IOC đã bị hủy";
            };
            String candBody = switch (eventType) {
                case "PLACED" -> "Cán bộ vận hành đã ghép bạn vào đợt thực tập " + batchId
                        + ". Vui lòng kiểm tra mục Thực tập IOC trong hồ sơ.";
                case "COMPLETED" -> "Đợt thực tập " + batchId + " của bạn đã được xác nhận hoàn thành.";
                default -> "Bản ghi ghép vào đợt thực tập " + batchId + " của bạn đã được Cán bộ vận hành hủy bỏ.";
            };
            if (snapshot.userId() != null) {
                notificationClient.sendNotification(
                        snapshot.userId(),
                        "CANDIDATE",
                        "INTERNSHIP_PLACEMENT",
                        candTitle,
                        candBody,
                        "/profile/internships",
                        meta,
                        "placement-" + eventType.toLowerCase(Locale.ROOT) + "-cand:" + snapshot.placementId());
            }
            if (authHrClient != null && snapshot.companyId() != null) {
                String candLabel = StringUtils.hasText(snapshot.candidateEmail())
                        ? snapshot.candidateEmail() : "Thực tập sinh";
                String hrTitle = switch (eventType) {
                    case "PLACED" -> "Thực tập sinh đã được ghép vào đợt IOC";
                    case "COMPLETED" -> "Thực tập sinh đã hoàn thành đợt IOC";
                    default -> "Đã hủy ghép đợt thực tập IOC của thực tập sinh";
                };
                String hrBody = switch (eventType) {
                    case "PLACED" -> candLabel + " đã được Cán bộ vận hành ghép vào đợt thực tập " + batchId + ".";
                    case "COMPLETED" -> candLabel + " đã được xác nhận hoàn thành đợt thực tập " + batchId + ".";
                    default -> "Cán bộ vận hành đã hủy ghép " + candLabel + " khỏi đợt thực tập " + batchId + ".";
                };
                List<UUID> hrIds = authHrClient.findActiveHrUserIdsByCompany(snapshot.companyId()).stream()
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
                if (hrIds.size() == 1) {
                    UUID hrId = hrIds.get(0);
                    notificationClient.sendNotification(
                            hrId,
                            "HR",
                            "INTERNSHIP_PLACEMENT",
                            hrTitle,
                            hrBody,
                            "/hr/interns",
                            meta,
                            "placement-" + eventType.toLowerCase(Locale.ROOT) + "-hr:" + snapshot.placementId() + ":" + hrId);
                } else if (!hrIds.isEmpty()) {
                    notificationClient.sendNotificationsBatch(hrIds.stream()
                            .map(hrId -> new NotificationClient.BatchNotificationItem(
                                    hrId,
                                    "HR",
                                    "INTERNSHIP_PLACEMENT",
                                    hrTitle,
                                    hrBody,
                                    "/hr/interns",
                                    meta,
                                    "placement-" + eventType.toLowerCase(Locale.ROOT) + "-hr:" + snapshot.placementId() + ":" + hrId))
                            .toList());
                }
            }
            if (snapshot.mentorId() != null && ("CANCELLED".equals(eventType) || "COMPLETED".equals(eventType))) {
                boolean isCompleted = "COMPLETED".equals(eventType);
                String candName = StringUtils.hasText(snapshot.candidateEmail())
                        ? snapshot.candidateEmail()
                        : "Thực tập sinh";
                String mentorTitle = isCompleted
                        ? "Thực tập sinh đã hoàn thành đợt " + batchId + " — nhắc chấm điểm"
                        : "Thực tập sinh đã bị hủy khỏi đợt IOC";
                String mentorBody = isCompleted
                        ? candName + " trong đợt " + batchId
                                + " đã hoàn thành thực tập. Vui lòng hoàn tất chấm điểm phiếu đánh giá cho học viên này."
                        : "Một thực tập sinh trong đợt " + batchId + " bạn phụ trách đã bị hủy ghép khỏi đợt.";
                notificationClient.sendNotification(
                        snapshot.mentorId(),
                        "MENTOR",
                        "INTERNSHIP_PLACEMENT",
                        mentorTitle,
                        mentorBody,
                        isCompleted ? "/mentor/evaluations" : "/mentor/interns",
                        meta,
                        "placement-" + eventType.toLowerCase(Locale.ROOT) + "-mentor:" + snapshot.placementId());
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo vòng đời thực tập ({}, placementId={}): {}",
                    snapshot.eventType(), snapshot.placementId(), ex.getMessage());
        }
    }

    public List<PlacementHistoryItem> getPlacementHistory() {
        return getPlacementHistory(0, 200);
    }

    public List<PlacementHistoryItem> getPlacementHistory(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(500, size));
        org.springframework.data.domain.Page<InternshipPlacement> paged =
                placementRepository.findAllByOrderByPlacedAtDesc(
                        org.springframework.data.domain.PageRequest.of(safePage, safeSize));
        List<InternshipPlacement> all = paged != null
                ? paged.getContent()
                : placementRepository.findAllByOrderByPlacedAtDesc();
        if (all == null || all.isEmpty()) {
            return List.of();
        }

        Map<UUID, JobDemandItem> jobsById = new HashMap<>();
        try {
            for (JobDemandItem j : fetchApprovedInternshipDemands()) {
                jobsById.put(j.jobId(), j);
            }
        } catch (Exception ex) {
            log.warn("Could not enrich placement history with job titles: {}", ex.getMessage());
        }

        List<UUID> appIds = all.stream().map(InternshipPlacement::getApplicationId).filter(Objects::nonNull).toList();
        Map<UUID, Recruitment> recruitmentById = new HashMap<>();
        if (!appIds.isEmpty()) {
            for (Recruitment r : recruitmentRepository.findAllById(appIds)) {
                recruitmentById.put(r.getId(), r);
            }
        }

        Set<UUID> userIds = new HashSet<>();
        for (InternshipPlacement p : all) {
            if (p.getUserId() != null) userIds.add(p.getUserId());
            if (p.getPlacedBy() != null) userIds.add(p.getPlacedBy());
            if (p.getCancelledBy() != null) userIds.add(p.getCancelledBy());
        }
        Map<UUID, String> userNames = userIds.isEmpty() ? Map.of() : userClient.getUserNamesByIds(userIds);

        List<PlacementHistoryItem> result = new ArrayList<>();
        for (InternshipPlacement p : all) {
            Recruitment r = recruitmentById.get(p.getApplicationId());
            String email = r != null ? r.getCandidate_email() : null;
            String candidateName = resolveDisplayName(userNames.get(p.getUserId()), email, "Ứng viên");
            String placedByName = resolveDisplayName(userNames.get(p.getPlacedBy()), null, "Cán bộ");
            String cancelledByName = p.getCancelledBy() != null
                    ? resolveDisplayName(userNames.get(p.getCancelledBy()), null, "Cán bộ")
                    : null;
            JobDemandItem job = jobsById.get(p.getJobId());
            result.add(new PlacementHistoryItem(
                    p.getId(),
                    p.getJobId(),
                    job != null ? job.title() : "Tin tuyển dụng",
                    job != null ? job.companyName() : "Doanh nghiệp",
                    p.getUserId(),
                    candidateName,
                    email,
                    p.getApplicationId(),
                    p.getBatchId(),
                    p.getStatus().name(),
                    p.getSource(),
                    p.getPlacedBy(),
                    placedByName,
                    p.getPlacedAt(),
                    p.getCancelledBy(),
                    cancelledByName,
                    p.getCancelledAt()));
        }
        return result;
    }

    private static String resolveDisplayName(String fetchedName, String fallbackEmail, String defaultLabel) {
        if (StringUtils.hasText(fetchedName) && !"Không có tên".equalsIgnoreCase(fetchedName.trim())) {
            return fetchedName;
        }
        if (StringUtils.hasText(fallbackEmail)) {
            return fallbackEmail;
        }
        return defaultLabel;
    }

    public List<CompanyInternDto> getCompanyInterns(UUID companyId) {
        return getCompanyInterns(companyId, null);
    }

    public List<CompanyInternDto> getCompanyInterns(UUID companyId, UUID hrUserId) {
        if (companyId == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn doanh nghiệp");
        }
        Set<UUID> excludedJobIds = (hrUserId != null && jobServiceClient != null)
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrUserId)
                : Set.of();
        List<InternshipPlacement> companyPlacements = placementRepository.findByCompanyIdAndStatusOrderByPlacedAtDesc(
                companyId, InternshipPlacement.Status.PLACED);
        if (companyPlacements == null || companyPlacements.isEmpty()) {
            return List.of();
        }
        if (!excludedJobIds.isEmpty()) {
            companyPlacements = companyPlacements.stream()
                    .filter(p -> p.getJobId() == null || !excludedJobIds.contains(p.getJobId()))
                    .toList();
            if (companyPlacements.isEmpty()) {
                return List.of();
            }
        }

        List<UUID> appIds = companyPlacements.stream().map(InternshipPlacement::getApplicationId).filter(Objects::nonNull).toList();
        Map<UUID, Recruitment> recruitmentById = appIds.isEmpty()
                ? Map.of()
                : recruitmentRepository.findByCompanyIdAndIdIn(companyId, appIds).stream()
                        .collect(Collectors.toMap(Recruitment::getId, r -> r));

        Set<UUID> userIds = companyPlacements.stream().map(InternshipPlacement::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> userNames = userIds.isEmpty() ? Map.of() : userClient.getUserNamesByIds(userIds);

        Set<UUID> distinctJobIds = companyPlacements.stream()
                .map(InternshipPlacement::getJobId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, JobSummaryPayload> jobSummaries = new java.util.concurrent.ConcurrentHashMap<>();
        distinctJobIds.parallelStream().forEach(jId -> {
            JobSummaryPayload summary = fetchJobSummary(jId);
            if (summary != null) {
                jobSummaries.put(jId, summary);
            }
        });

        Map<String, String> canonicalBatchNames = new HashMap<>();
        if (internshipBatchRepository != null) {
            try {
                for (InternshipBatch b : internshipBatchRepository.findAll()) {
                    if (b.getBatchCode() != null && StringUtils.hasText(b.getName())) {
                        canonicalBatchNames.put(b.getBatchCode().trim().toLowerCase(Locale.ROOT), b.getName().trim());
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not load canonical internship batch names: {}", ex.getMessage());
            }
        }

        Map<UUID, ProgressSnapshot> progressByPlacementId = new java.util.concurrent.ConcurrentHashMap<>();
        companyPlacements.parallelStream().forEach(p ->
                progressByPlacementId.put(p.getId(), fetchInternProgress(p.getUserId(), p.getBatchId())));

        List<CompanyInternDto> result = new ArrayList<>();
        for (InternshipPlacement p : companyPlacements) {
            Recruitment r = recruitmentById.get(p.getApplicationId());
            String fetchedName = userNames.get(p.getUserId());
            String internName = (StringUtils.hasText(fetchedName) && !"Không có tên".equalsIgnoreCase(fetchedName.trim()))
                    ? fetchedName
                    : (r != null && StringUtils.hasText(r.getCandidate_email()) ? r.getCandidate_email() : "Thực tập sinh");
            ProgressSnapshot progress = progressByPlacementId.getOrDefault(
                    p.getId(), new ProgressSnapshot(p.getBatchId(), null, 0, null, "Đang thực tập"));
            JobSummaryPayload jobSummary = p.getJobId() != null ? jobSummaries.get(p.getJobId()) : null;
            String resolvedBatchName = progress.batchName();
            if (StringUtils.hasText(p.getBatchId())) {
                String fromDb = canonicalBatchNames.get(p.getBatchId().trim().toLowerCase(Locale.ROOT));
                if (StringUtils.hasText(fromDb)) {
                    resolvedBatchName = fromDb;
                } else if (jobSummary != null && StringUtils.hasText(jobSummary.iocBatchName())
                        && (!StringUtils.hasText(resolvedBatchName) || resolvedBatchName.equalsIgnoreCase(p.getBatchId()))) {
                    resolvedBatchName = jobSummary.iocBatchName();
                }
            }
            String resolvedMentorEmail = StringUtils.hasText(progress.mentorEmail())
                    ? progress.mentorEmail()
                    : (StringUtils.hasText(p.getMentorEmail())
                            ? p.getMentorEmail()
                            : (jobSummary != null ? jobSummary.assignedMentorEmail() : null));
            result.add(new CompanyInternDto(
                    p.getId(),
                    p.getUserId(),
                    p.getJobId(),
                    jobSummary != null ? jobSummary.title() : null,
                    jobSummary != null ? jobSummary.position() : null,
                    jobSummary != null ? jobSummary.visibility() : ("PRIVATE_JD_ENROLL".equalsIgnoreCase(p.getSource()) ? "PRIVATE" : "PUBLIC"),
                    internName,
                    r != null ? r.getCandidate_email() : null,
                    p.getBatchId(),
                    resolvedBatchName,
                    resolvedMentorEmail,
                    progress.acceptedTasksCount(),
                    progress.finalScore(),
                    progress.statusLabel(),
                    p.getPlacedAt()));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public CompanyInternDetailDto getCompanyInternDetail(UUID companyId, UUID userId) {
        return getCompanyInternDetail(companyId, null, userId);
    }

    @Transactional(readOnly = true)
    public CompanyInternDetailDto getCompanyInternDetail(UUID companyId, UUID hrUserId, UUID userId) {
        if (companyId == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản HR chưa gắn doanh nghiệp");
        }
        if (userId == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy thực tập sinh");
        }

        Set<UUID> excludedJobIds = (hrUserId != null && jobServiceClient != null)
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, hrUserId)
                : Set.of();
        List<InternshipPlacement> userPlacements = placementRepository.findByUserIdAndStatusOrderByPlacedAtDesc(
                userId, InternshipPlacement.Status.PLACED);
        if (userPlacements.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy thực tập sinh trong doanh nghiệp của bạn");
        }

        List<UUID> appIds = userPlacements.stream().map(InternshipPlacement::getApplicationId).toList();
        List<Recruitment> companyRecruitments = recruitmentRepository.findByCompanyIdAndIdIn(companyId, appIds);
        if (companyRecruitments.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy thực tập sinh trong doanh nghiệp của bạn");
        }
        Map<UUID, Recruitment> recruitmentById = companyRecruitments.stream()
                .collect(Collectors.toMap(Recruitment::getId, r -> r));

        InternshipPlacement placement = userPlacements.stream()
                .filter(p -> recruitmentById.containsKey(p.getApplicationId()))
                .filter(p -> p.getJobId() == null || !excludedJobIds.contains(p.getJobId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy thực tập sinh trong doanh nghiệp của bạn"));

        Recruitment rec = recruitmentById.get(placement.getApplicationId());
        Map<UUID, String> userNames = userClient.getUserNamesByIds(Set.of(userId));
        String internName = resolveDisplayName(
                userNames.get(userId),
                rec != null ? rec.getCandidate_email() : null,
                "Thực tập sinh");

        InternProgressDetail detail = fetchInternDetailProgress(userId, placement.getBatchId());
        return new CompanyInternDetailDto(
                placement.getId(),
                userId,
                placement.getJobId(),
                internName,
                rec != null ? rec.getCandidate_email() : null,
                placement.getBatchId(),
                detail.batchName(),
                detail.topicName(),
                detail.mentorEmail(),
                detail.acceptedTasksCount(),
                detail.averageScore(),
                detail.finalScore(),
                detail.statusLabel(),
                detail.mentorComment(),
                detail.tasks(),
                detail.weeklyTasks(),
                placement.getPlacedAt());
    }

    private InternProgressDetail fetchInternDetailProgress(UUID userId, String batchId) {
        try {
            var listSpec = profileRestClient.get()
                    .uri("/api/v1/profiles/{userId}/internships", userId);
            if (StringUtils.hasText(internalServiceToken)) {
                listSpec = listSpec.header("X-Internal-Service-Token", internalServiceToken);
            } else {
                listSpec = listSpec.header("X-User-Id", userId.toString());
            }
            ProfileInternshipsEnvelope listEnvelope = listSpec.retrieve().body(ProfileInternshipsEnvelope.class);
            if (listEnvelope != null && listEnvelope.data() != null && !listEnvelope.data().isEmpty()) {
                ProfileInternshipPayload chosen = null;
                for (ProfileInternshipPayload item : listEnvelope.data()) {
                    if (item == null) continue;
                    if (chosen == null) chosen = item;
                    if (batchId != null && batchId.equalsIgnoreCase(item.batch_id())) {
                        chosen = item;
                        break;
                    }
                }
                if (chosen != null && chosen.id() != null) {
                    var detailSpec = profileRestClient.get()
                            .uri("/api/v1/profiles/{userId}/internships/{id}", userId, chosen.id());
                    if (StringUtils.hasText(internalServiceToken)) {
                        detailSpec = detailSpec.header("X-Internal-Service-Token", internalServiceToken);
                    } else {
                        detailSpec = detailSpec.header("X-User-Id", userId.toString());
                    }
                    ProfileInternshipDetailEnvelope detailEnv = detailSpec.retrieve()
                            .body(ProfileInternshipDetailEnvelope.class);
                    ProfileInternshipPayload payload = detailEnv != null && detailEnv.data() != null
                            ? detailEnv.data()
                            : chosen;
                    return toInternProgressDetail(payload, batchId);
                }
                if (chosen != null) {
                    return toInternProgressDetail(chosen, batchId);
                }
            }
        } catch (Exception ex) {
            log.warn("Could not fetch TT-03 intern detail for userId={}: {}", userId, ex.getMessage());
        }
        return new InternProgressDetail(batchId, null, null, 0, null, null, "Đang thực tập", null, List.of(), List.of());
    }

    private static InternProgressDetail toInternProgressDetail(ProfileInternshipPayload payload, String fallbackBatchId) {
        String batchName = StringUtils.hasText(payload.batch_name()) ? payload.batch_name() : fallbackBatchId;
        String topicName = StringUtils.hasText(payload.topic_name()) ? payload.topic_name() : null;
        String mentorEmail = StringUtils.hasText(payload.mentor_email()) ? payload.mentor_email() : null;

        List<InternTaskItem> tasks = new ArrayList<>();
        if (payload.tasks() != null) {
            for (ProfileInternshipTaskPayload t : payload.tasks()) {
                if (t == null || (t.accepted_at() == null && t.accepted_score() == null)) continue;
                tasks.add(new InternTaskItem(
                        t.id() != null ? t.id().toString() : UUID.randomUUID().toString(),
                        StringUtils.hasText(t.title()) ? t.title() : "Task",
                        t.accepted_score(),
                        normalizeIsoTimestamp(t.accepted_at())));
            }
        }

        List<WeeklyTaskCountItem> weekly = new ArrayList<>();
        if (payload.weeklyTasks() != null) {
            for (WeeklyTaskPayload w : payload.weeklyTasks()) {
                if (w == null) continue;
                weekly.add(new WeeklyTaskCountItem(
                        StringUtils.hasText(w.week()) ? w.week() : ("Tuần " + (w.weekIndex() != null ? w.weekIndex() : 1)),
                        w.weekIndex() != null ? w.weekIndex() : 1,
                        w.count() != null ? w.count() : 0));
            }
        }

        BigDecimal finalScore = payload.final_score();
        BigDecimal avgScore = payload.averageScore();
        if (avgScore == null && !tasks.isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            int count = 0;
            for (InternTaskItem t : tasks) {
                if (t.score() != null) {
                    sum = sum.add(t.score());
                    count++;
                }
            }
            if (count > 0) {
                avgScore = sum.divide(BigDecimal.valueOf(count), 2, java.math.RoundingMode.HALF_UP);
            }
        }

        int acceptedCount = payload.acceptedTasksCount() != null ? payload.acceptedTasksCount() : tasks.size();
        String statusLabel = resolveInternStatusLabel(payload.status(), finalScore);
        return new InternProgressDetail(
                batchName, topicName, mentorEmail, acceptedCount, avgScore, finalScore,
                statusLabel, payload.mentorComment(), tasks, weekly);
    }

    private static String normalizeIsoTimestamp(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Instant inst) return inst.toString();
        if (raw instanceof OffsetDateTime odt) return odt.toInstant().toString();
        String s = raw.toString().trim();
        if (s.isEmpty()) return null;
        if (s.length() >= 19 && s.charAt(10) == ' ') {
            return s.substring(0, 10) + "T" + s.substring(11) + "Z";
        }
        return s;
    }

    private ProgressSnapshot fetchInternProgress(UUID userId, String batchId) {
        try {
            var spec = profileRestClient.get()
                    .uri("/api/v1/profiles/{userId}/internships", userId);
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            } else {
                spec = spec.header("X-User-Id", userId.toString());
            }
            ProfileInternshipsEnvelope envelope = spec
                    .retrieve()
                    .body(ProfileInternshipsEnvelope.class);
            if (envelope != null && envelope.data() != null && !envelope.data().isEmpty()) {
                ProfileInternshipPayload chosen = null;
                for (ProfileInternshipPayload item : envelope.data()) {
                    if (item == null) continue;
                    if (chosen == null) {
                        chosen = item;
                    }
                    if (batchId != null && batchId.equalsIgnoreCase(item.batch_id())) {
                        chosen = item;
                        break;
                    }
                }
                if (chosen != null) {
                    String batchName = StringUtils.hasText(chosen.batch_name()) ? chosen.batch_name() : batchId;
                    String mentorEmail = StringUtils.hasText(chosen.mentor_email()) ? chosen.mentor_email() : null;
                    int taskCount = chosen.tasks() != null
                            ? (int) chosen.tasks().stream()
                                    .filter(t -> t != null && (t.accepted_at() != null || t.accepted_score() != null))
                                    .count()
                            : 0;
                    BigDecimal finalScore = chosen.final_score();
                    String statusLabel = resolveInternStatusLabel(chosen.status(), finalScore);
                    return new ProgressSnapshot(batchName, mentorEmail, taskCount, finalScore, statusLabel);
                }
            }
        } catch (Exception ex) {
            log.warn("Could not fetch TT-01 progress for userId={}: {}", userId, ex.getMessage());
        }
        return new ProgressSnapshot(batchId, null, 0, null, "Đang thực tập");
    }

    private JobSummaryPayload fetchJobSummary(UUID jobId) {
        if (jobId == null) return null;
        try {
            var spec = jobRestClient.get().uri("/api/v1/jobs/internal/{jobId}/skills-detail", jobId);
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            JobSummaryEnvelope envelope = spec.retrieve().body(JobSummaryEnvelope.class);
            return envelope != null ? envelope.data() : null;
        } catch (Exception ex) {
            log.debug("Could not fetch job summary for jobId={}: {}", jobId, ex.getMessage());
            return null;
        }
    }

    private List<JobDemandItem> fetchApprovedInternshipDemands() {
        try {
            var spec = jobRestClient.get().uri("/api/v1/jobs/internal/internship-demands");
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            JobDemandEnvelope envelope = spec.retrieve().body(JobDemandEnvelope.class);
            return envelope != null && envelope.data() != null ? envelope.data() : List.of();
        } catch (Exception ex) {
            log.error("Failed to fetch approved internship demands from job-service: {}", ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Không thể tải danh sách nhu cầu thực tập từ job-service");
        }
    }

    static String resolveLmsUserId(UUID userId, String email) {
        if (userId != null && KNOWN_UUID_TO_STUDENT.containsKey(userId.toString())) {
            return KNOWN_UUID_TO_STUDENT.get(userId.toString());
        }
        if (StringUtils.hasText(email) && email.contains("@")) {
            String prefix = email.split("@")[0].toLowerCase(Locale.ROOT);
            if (prefix.startsWith("candidate")) {
                try {
                    int num = Integer.parseInt(prefix.replace("candidate", ""));
                    return String.format("std-%03d", num);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return userId != null ? userId.toString() : "";
    }

    private record ProfileInternshipsEnvelope(Boolean success, List<ProfileInternshipPayload> data) {
    }

    private record ProfileInternshipTaskPayload(
            UUID id,
            String title,
            BigDecimal accepted_score,
            Object accepted_at) {
    }

    private record ProfileInternshipDetailEnvelope(Boolean success, ProfileInternshipPayload data) {
    }

    private record WeeklyTaskPayload(String week, Integer weekIndex, Integer count) {
    }

    private static String resolveInternStatusLabel(String rawStatus, BigDecimal finalScore) {
        String normalized = rawStatus != null ? rawStatus.trim() : "";
        if ("COMPLETED".equalsIgnoreCase(normalized) || "Đã hoàn thành".equalsIgnoreCase(normalized)) {
            return "Đã hoàn thành";
        }
        if ("CLOSED".equalsIgnoreCase(normalized) || "Đã đóng".equalsIgnoreCase(normalized)) {
            return "Đã đóng";
        }
        return finalScore != null ? "Đã có điểm" : "Đang thực tập";
    }

    private record ProfileInternshipPayload(
            UUID id,
            String batch_id,
            String batch_name,
            String topic_name,
            String mentor_email,
            String status,
            List<ProfileInternshipTaskPayload> tasks,
            Integer acceptedTasksCount,
            BigDecimal averageScore,
            List<WeeklyTaskPayload> weeklyTasks,
            String mentorComment,
            BigDecimal final_score) {
    }

    private record InternProgressDetail(
            String batchName,
            String topicName,
            String mentorEmail,
            int acceptedTasksCount,
            BigDecimal averageScore,
            BigDecimal finalScore,
            String statusLabel,
            String mentorComment,
            List<InternTaskItem> tasks,
            List<WeeklyTaskCountItem> weeklyTasks) {
    }

    public record InternTaskItem(
            String id,
            String title,
            BigDecimal score,
            String acceptedAt) {
    }

    public record WeeklyTaskCountItem(
            String week,
            int weekIndex,
            int count) {
    }

    public record CompanyInternDetailDto(
            UUID placementId,
            UUID userId,
            UUID jobId,
            String internName,
            String candidateEmail,
            String batchId,
            String batchName,
            String topicName,
            String mentorEmail,
            int acceptedTasksCount,
            BigDecimal averageScore,
            BigDecimal finalScore,
            String status,
            String mentorComment,
            List<InternTaskItem> tasks,
            List<WeeklyTaskCountItem> weeklyTasks,
            Instant placedAt) {
    }

    private record ProgressSnapshot(
            String batchName,
            String mentorEmail,
            int acceptedTasksCount,
            BigDecimal finalScore,
            String statusLabel) {
    }

    private record JobDemandItem(
            UUID jobId,
            String title,
            UUID companyId,
            String companyName,
            String preferredBatch,
            Integer durationWeeks,
            Integer quantity,
            LocalDate deadline) {
    }

    private record JobDemandEnvelope(Boolean success, List<JobDemandItem> data) {
    }

    public record PlaceInternRequest(UUID jobId, UUID userId, String batchId) {
    }

    public record HiredCandidateItem(
            UUID applicationId,
            UUID userId,
            String candidateName,
            String candidateEmail,
            java.time.LocalDateTime hiredAt) {
    }

    public record PlacedCandidateItem(
            UUID placementId,
            UUID applicationId,
            UUID userId,
            String candidateName,
            String candidateEmail,
            String batchId,
            Instant placedAt) {
    }

    public record InternshipDemandDto(
            UUID jobId,
            String title,
            UUID companyId,
            String companyName,
            String preferredBatch,
            Integer durationWeeks,
            Integer quantity,
            LocalDate deadline,
            int hiredPendingCount,
            List<HiredCandidateItem> hiredCandidates,
            List<PlacedCandidateItem> placedCandidates) {
    }

    public record PlacementResponse(
            UUID id,
            UUID jobId,
            UUID userId,
            UUID applicationId,
            String batchId,
            String lmsUserId,
            String status,
            Instant placedAt,
            Instant cancelledAt) {
        static PlacementResponse from(InternshipPlacement p, String lmsUserId) {
            return new PlacementResponse(
                    p.getId(),
                    p.getJobId(),
                    p.getUserId(),
                    p.getApplicationId(),
                    p.getBatchId(),
                    lmsUserId,
                    p.getStatus().name(),
                    p.getPlacedAt(),
                    p.getCancelledAt());
        }
    }

    private record JobSummaryEnvelope(Boolean success, JobSummaryPayload data) {
    }

    private record JobSummaryPayload(
            UUID jobId,
            String title,
            String position,
            String visibility,
            String assignedMentorEmail,
            String iocBatchId,
            String iocBatchName) {
    }

    public record CompanyInternDto(
            UUID placementId,
            UUID userId,
            UUID jobId,
            String jobTitle,
            String jobPosition,
            String jobVisibility,
            String internName,
            String candidateEmail,
            String batchId,
            String batchName,
            String mentorEmail,
            int acceptedTasksCount,
            BigDecimal finalScore,
            String status,
            Instant placedAt) {
        public CompanyInternDto(
                UUID placementId,
                UUID userId,
                UUID jobId,
                String internName,
                String candidateEmail,
                String batchId,
                String batchName,
                String mentorEmail,
                int acceptedTasksCount,
                BigDecimal finalScore,
                String status,
                Instant placedAt) {
            this(placementId, userId, jobId, null, null, null, internName, candidateEmail,
                    batchId, batchName, mentorEmail, acceptedTasksCount, finalScore, status, placedAt);
        }
    }

    public record PlacementHistoryItem(
            UUID id,
            UUID jobId,
            String jobTitle,
            String companyName,
            UUID userId,
            String candidateName,
            String candidateEmail,
            UUID applicationId,
            String batchId,
            String status,
            String source,
            UUID placedBy,
            String placedByName,
            Instant placedAt,
            UUID cancelledBy,
            String cancelledByName,
            Instant cancelledAt) {
    }

    public record InternalEnrollCandidateItem(UUID userId, String email, String fullName) {}

    public record InternalIocEnrollRequest(
            UUID jobId,
            UUID companyId,
            String batchId,
            UUID mentorId,
            String mentorEmail,
            UUID actorId,
            List<InternalEnrollCandidateItem> candidates
    ) {}

    public record RejectedEnrollItem(UUID userId, String code, String message) {}

    public record InternalIocEnrollResponse(
            int enrolledCount,
            List<UUID> placementIds,
            List<String> warnings,
            List<UUID> acceptedUserIds,
            List<RejectedEnrollItem> rejected
    ) {
        public InternalIocEnrollResponse(int enrolledCount, List<UUID> placementIds, List<String> warnings) {
            this(enrolledCount, placementIds, warnings, List.of(), List.of());
        }
    }

    public record ReleasePlacementsRequest(
            UUID jobId,
            String batchId,
            List<UUID> userIds,
            String targetStatus,
            UUID actorId,
            String reason
    ) {}

    public record CandidatePlacementSummary(
            UUID placementId,
            UUID jobId,
            String batchId,
            UUID mentorId,
            String mentorEmail,
            String source,
            Instant placedAt
    ) {}

    @Transactional
    public InternalIocEnrollResponse bulkEnrollInternalIoc(InternalIocEnrollRequest request) {
        if (request == null || request.jobId() == null || !StringUtils.hasText(request.batchId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thiếu jobId hoặc batchId để ghi danh thực tập nội bộ");
        }
        String batchId = request.batchId().trim();
        List<InternalEnrollCandidateItem> candidates = request.candidates() != null ? request.candidates() : List.of();
        List<UUID> placementIds = new ArrayList<>();
        List<UUID> acceptedUserIds = new ArrayList<>();
        List<RejectedEnrollItem> rejected = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (InternalEnrollCandidateItem c : candidates) {
            if (c == null || c.userId() == null) continue;
            UUID userId = c.userId();
            if (eligibilityService != null && !eligibilityService.isEligibleForInternship(userId, request.jobId())) {
                String msg = "Ứng viên đã có vị trí thực tập đang hoạt động ở tin tuyển dụng hoặc đợt khác";
                rejected.add(new RejectedEnrollItem(userId, "ACTIVE_INTERNSHIP_EXISTS", msg));
                warnings.add("Bỏ qua ứng viên " + userId + ": " + msg);
                continue;
            }

            List<Recruitment> existingRecs = recruitmentRepository.findByJobIdAndUserIdOrderByUpdatedAtDesc(request.jobId(), userId);
            Recruitment recruitment;
            RecruitmentStatus previousStatus = null;
            boolean shouldRecordHistory = false;
            if (!existingRecs.isEmpty()) {
                recruitment = existingRecs.get(0);
                previousStatus = recruitment.getStatus();
                shouldRecordHistory = previousStatus != RecruitmentStatus.HIRED;
                recruitment.setStatus(RecruitmentStatus.HIRED);
                if (request.companyId() != null && recruitment.getCompany_id() == null) {
                    recruitment.setCompany_id(request.companyId());
                }
                if (StringUtils.hasText(c.email()) && !StringUtils.hasText(recruitment.getCandidate_email())) {
                    recruitment.setCandidate_email(c.email().trim());
                }
                recruitment.setIocBatchId(batchId);
                if (!StringUtils.hasText(recruitment.getSource())) {
                    recruitment.setSource("INTERNAL_IOC");
                }
                recruitment = recruitmentRepository.save(recruitment);
            } else {
                shouldRecordHistory = true;
                Recruitment created = new Recruitment();
                created.setJob_id(request.jobId());
                created.setCompany_id(request.companyId());
                created.setUser_id(userId);
                created.setCandidate_email(StringUtils.hasText(c.email()) ? c.email().trim() : null);
                created.setStatus(RecruitmentStatus.HIRED);
                created.setSource("INTERNAL_IOC");
                created.setIocBatchId(batchId);
                recruitment = recruitmentRepository.save(created);
            }
            if (shouldRecordHistory && statusHistoryRepository != null) {
                com.example.recruitment_service.entity.RecruitmentStatusHistory history =
                        new com.example.recruitment_service.entity.RecruitmentStatusHistory();
                history.setRecruitmentId(recruitment.getId());
                history.setFromStatus(previousStatus != null ? previousStatus : RecruitmentStatus.HIRED);
                history.setToStatus(RecruitmentStatus.HIRED);
                history.setActor_id(request.actorId() != null ? request.actorId() : userId);
                history.setNote("Ghi danh thực tập nội bộ IOC đợt " + batchId);
                statusHistoryRepository.save(history);
            }

            InternshipPlacement placement = placementRepository
                    .findFirstByJobIdAndUserIdAndStatus(request.jobId(), userId, InternshipPlacement.Status.PLACED)
                    .orElseGet(InternshipPlacement::new);
            placement.setJobId(request.jobId());
            placement.setUserId(userId);
            placement.setApplicationId(recruitment.getId());
            placement.setBatchId(batchId);
            placement.setStatus(InternshipPlacement.Status.PLACED);
            placement.setSource("PRIVATE_JD_ENROLL");
            placement.setMentorId(request.mentorId());
            placement.setMentorEmail(StringUtils.hasText(request.mentorEmail()) ? request.mentorEmail().trim() : null);
            if (placement.getPlacedBy() == null) {
                placement.setPlacedBy(request.actorId());
            }
            if (placement.getPlacedAt() == null) {
                placement.setPlacedAt(Instant.now());
            }
            InternshipPlacement savedPlacement;
            try {
                savedPlacement = placementRepository.save(placement);
            } catch (DataIntegrityViolationException ex) {
                String msg = "Ứng viên đã có vị trí thực tập đang hoạt động ở tin tuyển dụng hoặc đợt khác";
                rejected.add(new RejectedEnrollItem(userId, "ACTIVE_INTERNSHIP_EXISTS", msg));
                warnings.add("Bỏ qua ứng viên " + userId + ": " + msg);
                continue;
            }
            placementIds.add(savedPlacement.getId());
            acceptedUserIds.add(userId);

            try {
                String lmsUserId = resolveLmsUserId(userId, recruitment.getCandidate_email());
                pmBatchClient.addBatchMember(batchId, lmsUserId);
            } catch (Exception ex) {
                log.warn("Không đồng bộ được PM batch {} cho user {}: {}", batchId, userId, ex.getMessage());
                warnings.add("PM batch sync warning cho user " + userId + ": " + ex.getMessage());
            }
        }

        return new InternalIocEnrollResponse(placementIds.size(), placementIds, warnings, acceptedUserIds, rejected);
    }

    @Transactional
    public int releasePlacements(ReleasePlacementsRequest request) {
        if (request == null) {
            return 0;
        }
        String target = StringUtils.hasText(request.targetStatus())
                ? request.targetStatus().trim().toUpperCase(java.util.Locale.ROOT)
                : "CLOSED";
        InternshipPlacement.Status nextStatus = "COMPLETED".equals(target)
                ? InternshipPlacement.Status.COMPLETED
                : InternshipPlacement.Status.CANCELLED;
        boolean isRemoved = "REMOVED".equals(target);

        List<InternshipPlacement> candidates;
        if (request.jobId() != null) {
            candidates = placementRepository.findByJobIdInAndStatus(
                    List.of(request.jobId()), InternshipPlacement.Status.PLACED);
        } else if (StringUtils.hasText(request.batchId())) {
            candidates = placementRepository.findByBatchIdAndStatus(
                    request.batchId().trim(), InternshipPlacement.Status.PLACED);
        } else if (request.userIds() != null && !request.userIds().isEmpty()) {
            candidates = placementRepository.findByUserIdInAndStatus(
                    request.userIds(), InternshipPlacement.Status.PLACED);
        } else {
            return 0;
        }

        Set<UUID> filterUsers = request.userIds() != null && !request.userIds().isEmpty()
                ? new java.util.HashSet<>(request.userIds())
                : null;
        int released = 0;
        Instant now = Instant.now();
        for (InternshipPlacement p : candidates) {
            if (filterUsers != null && !filterUsers.contains(p.getUserId())) {
                continue;
            }
            p.setStatus(nextStatus);
            if (nextStatus == InternshipPlacement.Status.COMPLETED) {
                p.setCompletedBy(request.actorId());
                p.setCompletedAt(now);
            } else {
                p.setCancelledBy(request.actorId());
                p.setCancelledAt(now);
            }
            placementRepository.save(p);
            released++;

            if (isRemoved && p.getJobId() != null && p.getUserId() != null) {
                for (Recruitment rec : recruitmentRepository.findByJobIdAndUserIdOrderByUpdatedAtDesc(p.getJobId(), p.getUserId())) {
                    if (rec.getStatus() == RecruitmentStatus.HIRED) {
                        rec.setStatus(RecruitmentStatus.WITHDRAWN);
                        recruitmentRepository.save(rec);
                    }
                }
            }
        }
        return released;
    }

    public void notifyJobAndProfileReleaseAfterCommit(
            UUID jobId,
            String batchId,
            List<UUID> userIds,
            String targetStatus,
            UUID actorId,
            String reason) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        if (jobId != null) payload.put("jobId", jobId);
        if (StringUtils.hasText(batchId)) payload.put("batchId", batchId.trim());
        if (userIds != null && !userIds.isEmpty()) payload.put("userIds", List.copyOf(userIds));
        payload.put("targetStatus", StringUtils.hasText(targetStatus) ? targetStatus.trim().toUpperCase(java.util.Locale.ROOT) : "COMPLETED");
        if (actorId != null) payload.put("actorId", actorId);
        if (StringUtils.hasText(reason)) payload.put("reason", reason.trim());

        Runnable sync = () -> {
            postInternalQuietly(jobRestClient, "/api/v1/jobs/internal/ioc-enrollments/release", payload, "job-service");
            postInternalQuietly(profileRestClient, "/api/v1/profiles/internal/internships/status", payload, "profile-service");
        };
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            sync.run();
                        }
                    });
        } else {
            sync.run();
        }
    }

    private void postInternalQuietly(RestClient client, String uri, Map<String, Object> body, String serviceName) {
        if (client == null) return;
        try {
            var spec = client.post().uri(uri).contentType(org.springframework.http.MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(body).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Không đồng bộ được release IOC sang {} ({}): {}", serviceName, uri, ex.getMessage());
        }
    }

    public record InternalIocUnenrollRequest(
            UUID jobId,
            UUID userId,
            UUID actorId,
            String reason
    ) {}

    public record InternalIocUnenrollResponse(
            boolean placementCancelled,
            boolean recruitmentWithdrawn
    ) {}

    @Transactional
    public InternalIocUnenrollResponse unenrollInternalIoc(InternalIocUnenrollRequest request) {
        if (request == null || request.jobId() == null || request.userId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thiếu jobId hoặc userId để gỡ thực tập nội bộ");
        }
        boolean placementCancelled = false;
        Optional<InternshipPlacement> activePlacement = placementRepository
                .findFirstByJobIdAndUserIdAndStatus(request.jobId(), request.userId(), InternshipPlacement.Status.PLACED);
        if (activePlacement.isPresent()) {
            InternshipPlacement p = activePlacement.get();
            p.setStatus(InternshipPlacement.Status.CANCELLED);
            p.setCancelledBy(request.actorId());
            p.setCancelledAt(Instant.now());
            placementRepository.save(p);
            placementCancelled = true;
        }

        boolean recruitmentWithdrawn = false;
        List<Recruitment> recs = recruitmentRepository.findByJobIdAndUserIdOrderByUpdatedAtDesc(request.jobId(), request.userId());
        for (Recruitment rec : recs) {
            if (rec.getStatus() == RecruitmentStatus.HIRED) {
                rec.setStatus(RecruitmentStatus.WITHDRAWN);
                recruitmentRepository.save(rec);
                if (statusHistoryRepository != null) {
                    com.example.recruitment_service.entity.RecruitmentStatusHistory history =
                            new com.example.recruitment_service.entity.RecruitmentStatusHistory();
                    history.setRecruitmentId(rec.getId());
                    history.setFromStatus(RecruitmentStatus.HIRED);
                    history.setToStatus(RecruitmentStatus.WITHDRAWN);
                    history.setActor_id(request.actorId() != null ? request.actorId() : request.userId());
                    history.setNote(StringUtils.hasText(request.reason())
                            ? request.reason().trim()
                            : "Gỡ thực tập sinh khỏi đợt thực tập IOC");
                    statusHistoryRepository.save(history);
                }
                if (jdbcTemplate != null) {
                    try {
                        jdbcTemplate.update(
                                "UPDATE interview_schedules SET status = 'CANCELLED', updated_at = NOW() "
                                        + "WHERE status = 'SCHEDULED' AND round_id IN (SELECT id FROM interview_rounds WHERE recruitment_id = ?)",
                                rec.getId());
                        jdbcTemplate.update(
                                "UPDATE interview_slots SET status = 'CANCELLED' "
                                        + "WHERE status IN ('OPEN', 'PICKED') AND round_id IN (SELECT id FROM interview_rounds WHERE recruitment_id = ?)",
                                rec.getId());
                        jdbcTemplate.update(
                                "UPDATE offers SET status = 'DECLINED', decline_reason = 'IOC_UNENROLLED', updated_at = NOW() "
                                        + "WHERE status = 'SENT' AND application_id = ?",
                                rec.getId());
                    } catch (Exception ignored) {
                    }
                }
                recruitmentWithdrawn = true;
            }
        }
        return new InternalIocUnenrollResponse(placementCancelled, recruitmentWithdrawn);
    }

    @Transactional(readOnly = true)
    public List<CandidatePlacementSummary> getCandidateActivePlacements(UUID userId) {
        if (userId == null) return List.of();
        return placementRepository.findByUserIdAndStatusOrderByPlacedAtDesc(userId, InternshipPlacement.Status.PLACED)
                .stream()
                .map(p -> new CandidatePlacementSummary(
                        p.getId(),
                        p.getJobId(),
                        p.getBatchId(),
                        p.getMentorId(),
                        p.getMentorEmail(),
                        p.getSource(),
                        p.getPlacedAt()))
                .toList();
    }

    public record CandidatePlacementStatusSummary(
            UUID id,
            UUID jobId,
            String batchId,
            String status
    ) {}

    @Transactional(readOnly = true)
    public List<CandidatePlacementStatusSummary> getCandidatePlacementStatuses(UUID userId) {
        if (userId == null) return List.of();
        return placementRepository.findByUserIdOrderByPlacedAtDesc(userId)
                .stream()
                .map(p -> new CandidatePlacementStatusSummary(
                        p.getId(),
                        p.getJobId(),
                        p.getBatchId(),
                        p.getStatus() != null ? p.getStatus().name() : null))
                .toList();
    }
}
