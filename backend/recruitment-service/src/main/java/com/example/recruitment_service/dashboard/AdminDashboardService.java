package com.example.recruitment_service.dashboard;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardAlertsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardSummaryResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardTrendsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AiHealthBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AlertThresholdsSnapshot;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.CompaniesBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.DashboardAlertItem;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.JobsBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.RecruitmentBlock;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.SourceHealth;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.TrendBucket;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.UsersBlock;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.AiStatsData;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.AuthUserStatsData;
import com.example.recruitment_service.dashboard.AdminDashboardUpstreamClient.JobAdminStatsData;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;

import jakarta.annotation.PreDestroy;

@Service
public class AdminDashboardService {

    private static final Logger log = LoggerFactory.getLogger(AdminDashboardService.class);
    private static final DateTimeFormatter DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("dd/MM");
    private static final Set<RecruitmentStatus> INTERVIEW_OR_BEYOND = Set.of(
            RecruitmentStatus.INTERVIEW,
            RecruitmentStatus.OFFER,
            RecruitmentStatus.HIRED);
    private static final Set<RecruitmentStatus> OFFER_OR_BEYOND = Set.of(
            RecruitmentStatus.OFFER,
            RecruitmentStatus.HIRED);
    private static final Set<RecruitmentStatus> STALE_APPLICATION_STATUSES = Set.of(
            RecruitmentStatus.SUBMITTED,
            RecruitmentStatus.SCREENING);

    private final AdminDashboardUpstreamClient upstreamClient;
    private final RecruitmentRepository recruitmentRepository;
    private final InterviewScheduleRepository interviewScheduleRepository;
    private final OfferRepository offerRepository;
    private final AdminDashboardProperties properties;
    private final Clock clock;
    private final ExecutorService executor;
    private final ConcurrentHashMap<String, CacheEntry<?>> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> keyLocks = new ConcurrentHashMap<>();
    private com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository historyRepository;

    @Autowired(required = false)
    public void setHistoryRepository(
            com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    @Autowired
    public AdminDashboardService(
            AdminDashboardUpstreamClient upstreamClient,
            RecruitmentRepository recruitmentRepository,
            InterviewScheduleRepository interviewScheduleRepository,
            OfferRepository offerRepository,
            AdminDashboardProperties properties,
            Clock clock) {
        this.upstreamClient = upstreamClient;
        this.recruitmentRepository = recruitmentRepository;
        this.interviewScheduleRepository = interviewScheduleRepository;
        this.offerRepository = offerRepository;
        this.properties = properties;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.executor = Executors.newFixedThreadPool(16, runnable -> {
            Thread thread = new Thread(runnable, "admin-dashboard-worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void shutdownExecutor() {
        executor.shutdownNow();
    }

    public AdminDashboardSummaryResponse getSummary() {
        return getOrComputeCached("summary", this::computeSummary, AdminDashboardSummaryResponse::asCached);
    }

    public AdminDashboardTrendsResponse getTrends(String rangeRaw) {
        String range = normalizeRange(rangeRaw);
        return getOrComputeCached("trends:" + range, () -> computeTrends(range), AdminDashboardTrendsResponse::asCached);
    }

    public AdminDashboardAlertsResponse getAlerts() {
        return getOrComputeCached("alerts", this::computeAlerts, AdminDashboardAlertsResponse::asCached);
    }

    void clearCache() {
        cache.clear();
    }

    private <T> T getOrComputeCached(
            String key,
            Supplier<T> loader,
            java.util.function.BiFunction<T, Boolean, T> withCachedFlag) {
        int ttlSeconds = Math.max(0, properties.getCacheTtlSeconds());
        Instant now = Instant.now(clock);
        if (ttlSeconds > 0) {
            @SuppressWarnings("unchecked")
            CacheEntry<T> existing = (CacheEntry<T>) cache.get(key);
            if (existing != null && now.isBefore(existing.expiresAt())) {
                return withCachedFlag.apply(existing.value(), true);
            }
        }

        Object lock = keyLocks.computeIfAbsent(key, ignored -> new Object());
        synchronized (lock) {
            Instant recheckNow = Instant.now(clock);
            if (ttlSeconds > 0) {
                @SuppressWarnings("unchecked")
                CacheEntry<T> existing = (CacheEntry<T>) cache.get(key);
                if (existing != null && recheckNow.isBefore(existing.expiresAt())) {
                    return withCachedFlag.apply(existing.value(), true);
                }
            }
            T fresh = loader.get();
            if (ttlSeconds > 0) {
                cache.put(key, new CacheEntry<>(fresh, Instant.now(clock).plusSeconds(ttlSeconds)));
            }
            return withCachedFlag.apply(fresh, false);
        }
    }

    private AdminDashboardSummaryResponse computeSummary() {
        long timeoutMs = Math.max(300L, properties.getUpstreamTimeoutMs());
        int staleJobHours = properties.getAlerts().getStalePendingJobsHours();
        int aiWindowHours = properties.getAlerts().getAiWindowHours();

        CompletableFuture<Result<AuthUserStatsData>> authFuture = callAsync(
                "auth-service",
                upstreamClient::fetchAuthUserStats,
                timeoutMs);
        CompletableFuture<Result<JobAdminStatsData>> jobFuture = callAsync(
                "job-service",
                () -> upstreamClient.fetchJobAdminStats(staleJobHours),
                timeoutMs);
        CompletableFuture<Result<AiStatsData>> aiFuture = callAsync(
                "ai-career-service",
                () -> upstreamClient.fetchAiStats(aiWindowHours),
                timeoutMs);
        CompletableFuture<Result<RecruitmentBlock>> recruitmentFuture = callAsync(
                "recruitment-service",
                this::loadLocalRecruitmentBlock,
                timeoutMs);

        CompletableFuture.allOf(authFuture, jobFuture, aiFuture, recruitmentFuture).join();

        Result<AuthUserStatsData> authResult = authFuture.join();
        Result<JobAdminStatsData> jobResult = jobFuture.join();
        Result<AiStatsData> aiResult = aiFuture.join();
        Result<RecruitmentBlock> recruitmentResult = recruitmentFuture.join();

        UsersBlock usersBlock = toUsersBlock(authResult);
        CompaniesBlock companiesBlock = toCompaniesBlock(jobResult);
        JobsBlock jobsBlock = toJobsBlock(jobResult);
        RecruitmentBlock recruitmentBlock = recruitmentResult.ok()
                ? recruitmentResult.value()
                : RecruitmentBlock.degraded(recruitmentResult.errorMessage());
        AiHealthBlock aiBlock = toAiHealthBlock(aiResult);

        boolean degraded = usersBlock.degraded()
                || companiesBlock.degraded()
                || jobsBlock.degraded()
                || recruitmentBlock.degraded()
                || aiBlock.degraded();

        return new AdminDashboardSummaryResponse(
                usersBlock,
                companiesBlock,
                jobsBlock,
                recruitmentBlock,
                aiBlock,
                degraded,
                false,
                Instant.now(clock),
                Math.max(0, properties.getCacheTtlSeconds()));
    }

    private AdminDashboardTrendsResponse computeTrends(String range) {
        ZoneId zoneId = resolveZoneId();
        LocalDate today = Instant.now(clock).atZone(zoneId).toLocalDate();
        boolean isMonth = "month".equals(range);
        LocalDate fromDate = isMonth ? today.minusDays(29) : today.minusDays(6);
        LocalDateTime sinceUtc = fromDate.atStartOfDay(zoneId)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();

        List<BucketRange> bucketRanges = buildBucketRanges(fromDate, today, isMonth);
        try {
            List<Recruitment> records = recruitmentRepository.findAllCreatedSince(sinceUtc);
            Map<UUID, Set<RecruitmentStatus>> reachedByRecId = new java.util.HashMap<>();
            if (historyRepository != null && !records.isEmpty()) {
                List<UUID> recIds = records.stream().map(Recruitment::getId).filter(java.util.Objects::nonNull).toList();
                for (int start = 0; start < recIds.size(); start += 500) {
                    List<UUID> chunk = recIds.subList(start, Math.min(recIds.size(), start + 500));
                    for (Object[] row : historyRepository.findReachedStagesByRecruitmentIds(chunk, INTERVIEW_OR_BEYOND)) {
                        if (row[0] instanceof UUID rid && row[1] instanceof RecruitmentStatus st) {
                            reachedByRecId.computeIfAbsent(rid, k -> java.util.EnumSet.noneOf(RecruitmentStatus.class)).add(st);
                        }
                    }
                }
            }

            long[] applicationsPerBucket = new long[bucketRanges.size()];
            long[] interviewsPerBucket = new long[bucketRanges.size()];
            long[] offersPerBucket = new long[bucketRanges.size()];
            long[] hiredPerBucket = new long[bucketRanges.size()];

            long totalApplications = 0L;
            long interviewStageCount = 0L;
            long offerStageCount = 0L;
            long hiredCount = 0L;

            for (Recruitment rec : records) {
                if (rec.getCreated_at() == null) {
                    continue;
                }
                LocalDate localDate = rec.getCreated_at()
                        .atZone(ZoneOffset.UTC)
                        .withZoneSameInstant(zoneId)
                        .toLocalDate();
                if (localDate.isBefore(fromDate) || localDate.isAfter(today)) {
                    continue;
                }
                int bucketIdx = findBucketIndex(bucketRanges, localDate);
                if (bucketIdx < 0) {
                    continue;
                }

                RecruitmentStatus status = rec.getStatus();
                Set<RecruitmentStatus> histStages = rec.getId() != null ? reachedByRecId.getOrDefault(rec.getId(), Set.of()) : Set.of();
                boolean reachedInterview = (status != null && INTERVIEW_OR_BEYOND.contains(status))
                        || histStages.stream().anyMatch(INTERVIEW_OR_BEYOND::contains);
                boolean reachedOffer = (status != null && OFFER_OR_BEYOND.contains(status))
                        || histStages.stream().anyMatch(OFFER_OR_BEYOND::contains);

                applicationsPerBucket[bucketIdx]++;
                totalApplications++;

                if (reachedInterview) {
                    interviewsPerBucket[bucketIdx]++;
                    interviewStageCount++;
                }
                if (reachedOffer) {
                    offersPerBucket[bucketIdx]++;
                    offerStageCount++;
                }
                if (status == RecruitmentStatus.HIRED) {
                    hiredPerBucket[bucketIdx]++;
                    hiredCount++;
                }
            }

            List<TrendBucket> points = new ArrayList<>(bucketRanges.size());
            for (int i = 0; i < bucketRanges.size(); i++) {
                BucketRange br = bucketRanges.get(i);
                long apps = applicationsPerBucket[i];
                long interviews = interviewsPerBucket[i];
                long offers = offersPerBucket[i];
                long hired = hiredPerBucket[i];
                double conversionRate = percentage(hired, apps);
                points.add(new TrendBucket(br.key(), br.label(), apps, interviews, offers, hired, conversionRate));
            }

            return new AdminDashboardTrendsResponse(
                    range,
                    fromDate,
                    today,
                    totalApplications,
                    interviewStageCount,
                    offerStageCount,
                    hiredCount,
                    percentage(interviewStageCount, totalApplications),
                    percentage(offerStageCount, totalApplications),
                    percentage(hiredCount, totalApplications),
                    points,
                    false,
                    null,
                    false,
                    Instant.now(clock),
                    Math.max(0, properties.getCacheTtlSeconds()));
        } catch (RuntimeException ex) {
            log.warn("Failed to compute recruitment trends for range={}: {}", range, ex.getMessage());
            return new AdminDashboardTrendsResponse(
                    range,
                    fromDate,
                    today,
                    0L,
                    0L,
                    0L,
                    0L,
                    0.0,
                    0.0,
                    0.0,
                    List.of(),
                    true,
                    "Không thể tải dữ liệu xu hướng tuyển dụng: " + safeMessage(ex),
                    false,
                    Instant.now(clock),
                    Math.max(0, properties.getCacheTtlSeconds()));
        }
    }

    private AdminDashboardAlertsResponse computeAlerts() {
        long timeoutMs = Math.max(300L, properties.getUpstreamTimeoutMs());
        AdminDashboardProperties.AlertsConfig alertCfg = properties.getAlerts();

        CompletableFuture<Result<AuthUserStatsData>> authFuture = callAsync(
                "auth-service",
                upstreamClient::fetchAuthUserStats,
                timeoutMs);
        CompletableFuture<Result<JobAdminStatsData>> jobFuture = callAsync(
                "job-service",
                () -> upstreamClient.fetchJobAdminStats(alertCfg.getStalePendingJobsHours()),
                timeoutMs);
        CompletableFuture<Result<AiStatsData>> aiFuture = callAsync(
                "ai-career-service",
                () -> upstreamClient.fetchAiStats(alertCfg.getAiWindowHours()),
                timeoutMs);
        CompletableFuture<Result<LocalBacklogData>> recruitmentFuture = callAsync(
                "recruitment-service",
                () -> loadLocalBacklog(alertCfg.getStaleApplicationsHours()),
                timeoutMs);

        CompletableFuture.allOf(authFuture, jobFuture, aiFuture, recruitmentFuture).join();

        Result<AuthUserStatsData> authResult = authFuture.join();
        Result<JobAdminStatsData> jobResult = jobFuture.join();
        Result<AiStatsData> aiResult = aiFuture.join();
        Result<LocalBacklogData> recruitmentResult = recruitmentFuture.join();

        List<DashboardAlertItem> items = new ArrayList<>();
        Map<String, SourceHealth> sources = new LinkedHashMap<>();

        if (jobResult.ok()) {
            sources.put("job", SourceHealth.healthy());
            JobAdminStatsData jobs = jobResult.value();
            if (jobs.stalePendingJobs() > 0) {
                items.add(new DashboardAlertItem(
                        "backlog-pending-jobs",
                        "BACKLOG_JOBS",
                        jobs.stalePendingJobs() >= 5 ? "HIGH" : "MEDIUM",
                        "Tin tuyển dụng chờ duyệt tồn đọng",
                        String.format(
                                "Có %d tin tuyển dụng ở trạng thái PENDING quá %d giờ chưa được duyệt (tổng %d tin đang chờ).",
                                jobs.stalePendingJobs(),
                                alertCfg.getStalePendingJobsHours(),
                                jobs.jobsPending()),
                        jobs.stalePendingJobs(),
                        jobs.stalePendingJobs(),
                        alertCfg.getStalePendingJobsHours(),
                        "/staff/jobs",
                        "Đi tới duyệt tin",
                        "job-service"));
            }
        } else {
            sources.put("job", SourceHealth.failed(jobResult.errorMessage()));
        }

        if (recruitmentResult.ok()) {
            sources.put("recruitment", SourceHealth.healthy());
            LocalBacklogData backlog = recruitmentResult.value();
            if (backlog.staleApplications() > 0) {
                items.add(new DashboardAlertItem(
                        "backlog-applications",
                        "BACKLOG_APPLICATIONS",
                        backlog.staleApplications() >= 10 ? "HIGH" : "MEDIUM",
                        "Hồ sơ ứng tuyển tồn đọng chưa xử lý",
                        String.format(
                                "Có %d đơn ứng tuyển (SUBMITTED/SCREENING) quá %d giờ chưa được xử lý chuyển vòng.",
                                backlog.staleApplications(),
                                alertCfg.getStaleApplicationsHours()),
                        backlog.staleApplications(),
                        backlog.staleApplications(),
                        alertCfg.getStaleApplicationsHours(),
                        "/staff/reports",
                        "Xem báo cáo tuyển dụng",
                        "recruitment-service"));
            }
            if (backlog.overdueOffers() > 0) {
                items.add(new DashboardAlertItem(
                        "overdue-offers",
                        "OVERDUE_OFFERS",
                        "HIGH",
                        "Offer quá hạn phản hồi",
                        String.format(
                                "Có %d thư mời nhận việc (SENT) đã quá hạn phản hồi cần rà soát hoặc đóng lại.",
                                backlog.overdueOffers()),
                        backlog.overdueOffers(),
                        backlog.overdueOffers(),
                        0.0,
                        "/staff/reports",
                        "Kiểm tra Offer",
                        "recruitment-service"));
            }
        } else {
            sources.put("recruitment", SourceHealth.failed(recruitmentResult.errorMessage()));
        }

        if (aiResult.ok()) {
            sources.put("ai", SourceHealth.healthy());
            AiStatsData ai = aiResult.value();
            if (ai.totalRequests() >= alertCfg.getAiMinSamples()
                    && ai.fallbackRatePercent() >= alertCfg.getAiFallbackRateThresholdPercent()) {
                items.add(new DashboardAlertItem(
                        "ai-high-fallback",
                        "AI_HIGH_FALLBACK",
                        ai.fallbackRatePercent() >= alertCfg.getAiFallbackRateThresholdPercent() * 2 ? "HIGH" : "MEDIUM",
                        "Tỷ lệ AI Fallback / Lỗi cao",
                        String.format(
                                "Tỷ lệ AI fallback đạt %.1f%% (%d/%d lượt trong %d giờ qua, vượt ngưỡng %.1f%%).",
                                ai.fallbackRatePercent(),
                                ai.fallbackCount(),
                                ai.totalRequests(),
                                alertCfg.getAiWindowHours(),
                                alertCfg.getAiFallbackRateThresholdPercent()),
                        ai.fallbackCount(),
                        ai.fallbackRatePercent(),
                        alertCfg.getAiFallbackRateThresholdPercent(),
                        "/admin/ai-logs",
                        "Xem nhật ký AI",
                        "ai-career-service"));
            }
        } else {
            sources.put("ai", SourceHealth.failed(aiResult.errorMessage()));
        }

        if (authResult.ok()) {
            sources.put("auth", SourceHealth.healthy());
            AuthUserStatsData auth = authResult.value();
            if (auth.lockedCount() >= alertCfg.getLockedAccountsThreshold()) {
                items.add(new DashboardAlertItem(
                        "locked-accounts",
                        "LOCKED_ACCOUNTS",
                        auth.lockedCount() >= 5 ? "HIGH" : "LOW",
                        "Tài khoản đang bị khóa",
                        String.format(
                                "Hiện có %d tài khoản đang ở trạng thái LOCKED cần kiểm tra hoặc mở khóa nếu cần.",
                                auth.lockedCount()),
                        auth.lockedCount(),
                        auth.lockedCount(),
                        alertCfg.getLockedAccountsThreshold(),
                        "/admin/users",
                        "Quản lý người dùng",
                        "auth-service"));
            }
        } else {
            sources.put("auth", SourceHealth.failed(authResult.errorMessage()));
        }

        boolean degraded = !authResult.ok() || !jobResult.ok() || !aiResult.ok() || !recruitmentResult.ok();
        AlertThresholdsSnapshot thresholds = new AlertThresholdsSnapshot(
                alertCfg.getStalePendingJobsHours(),
                alertCfg.getStaleApplicationsHours(),
                alertCfg.getAiWindowHours(),
                alertCfg.getAiFallbackRateThresholdPercent(),
                alertCfg.getAiMinSamples(),
                alertCfg.getLockedAccountsThreshold());

        return new AdminDashboardAlertsResponse(
                items,
                thresholds,
                sources,
                degraded,
                false,
                Instant.now(clock),
                Math.max(0, properties.getCacheTtlSeconds()));
    }

    private <T> CompletableFuture<Result<T>> callAsync(String serviceName, Supplier<T> supplier, long timeoutMs) {
        return CompletableFuture.supplyAsync(supplier, executor)
                .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .handle((value, throwable) -> {
                    if (throwable == null) {
                        return Result.success(value);
                    }
                    Throwable cause = throwable.getCause() != null ? throwable.getCause() : throwable;
                    String message = cause instanceof TimeoutException
                            ? serviceName + " timeout sau " + timeoutMs + "ms"
                            : serviceName + " tạm thời gián đoạn (" + safeMessage(cause) + ")";
                    log.warn("Admin dashboard upstream degradation for {}: {}", serviceName, message);
                    return Result.failure(message);
                });
    }

    private RecruitmentBlock loadLocalRecruitmentBlock() {
        Map<String, Long> appByStatus = new LinkedHashMap<>();
        for (RecruitmentStatus status : RecruitmentStatus.values()) {
            appByStatus.put(status.name(), 0L);
        }
        long appsTotal = 0L;
        for (Object[] row : recruitmentRepository.countGroupByStatus()) {
            if (row[0] instanceof RecruitmentStatus status && row[1] instanceof Number count) {
                long value = count.longValue();
                appByStatus.put(status.name(), value);
                appsTotal += value;
            }
        }

        long interviewsScheduled = 0L;
        long interviewsDone = 0L;
        long interviewsCancelled = 0L;
        for (Object[] row : interviewScheduleRepository.countGroupByStatus()) {
            if (row[0] instanceof InterviewScheduleStatus status && row[1] instanceof Number count) {
                long value = count.longValue();
                switch (status) {
                    case SCHEDULED -> interviewsScheduled = value;
                    case DONE -> interviewsDone = value;
                    case CANCELLED -> interviewsCancelled = value;
                }
            }
        }
        long interviewsTotal = interviewsScheduled + interviewsDone + interviewsCancelled;

        long offersSent = 0L;
        long offersAccepted = 0L;
        long offersDeclined = 0L;
        long offersExpired = 0L;
        for (Object[] row : offerRepository.countGroupByStatus()) {
            if (row[0] instanceof OfferStatus status && row[1] instanceof Number count) {
                long value = count.longValue();
                switch (status) {
                    case SENT -> offersSent = value;
                    case ACCEPTED -> offersAccepted = value;
                    case DECLINED -> offersDeclined = value;
                    case EXPIRED -> offersExpired = value;
                }
            }
        }
        long offersTotal = offersSent + offersAccepted + offersDeclined + offersExpired;
        long hiredTotal = appByStatus.getOrDefault(RecruitmentStatus.HIRED.name(), 0L);

        return new RecruitmentBlock(
                false,
                null,
                appsTotal,
                appByStatus,
                interviewsTotal,
                interviewsScheduled,
                interviewsDone,
                interviewsCancelled,
                offersTotal,
                offersSent,
                offersAccepted,
                offersDeclined,
                offersExpired,
                hiredTotal);
    }

    private LocalBacklogData loadLocalBacklog(int staleApplicationsHours) {
        int safeHours = Math.max(1, staleApplicationsHours);
        Instant now = Instant.now(clock);
        LocalDateTime cutoff = LocalDateTime.ofInstant(now.minus(safeHours, ChronoUnit.HOURS), ZoneOffset.UTC);
        long staleApplications = recruitmentRepository.countStaleByStatuses(STALE_APPLICATION_STATUSES, cutoff);
        long overdueOffers = offerRepository.countOverdueSentOffers(now);
        return new LocalBacklogData(staleApplications, overdueOffers);
    }

    private UsersBlock toUsersBlock(Result<AuthUserStatsData> authResult) {
        if (!authResult.ok()) {
            return UsersBlock.degraded(authResult.errorMessage());
        }
        AuthUserStatsData data = authResult.value();
        Map<String, Long> byRole = data.byRole() != null ? data.byRole() : Map.of();
        Map<String, Long> byStatus = data.byStatus() != null ? data.byStatus() : Map.of();
        long active = byStatus.getOrDefault("ACTIVE", 0L);
        long locked = data.lockedCount() > 0 ? data.lockedCount() : byStatus.getOrDefault("LOCKED", 0L);
        return new UsersBlock(false, null, data.total(), active, locked, byRole, byStatus);
    }

    private CompaniesBlock toCompaniesBlock(Result<JobAdminStatsData> jobResult) {
        if (!jobResult.ok()) {
            return CompaniesBlock.degraded(jobResult.errorMessage());
        }
        JobAdminStatsData data = jobResult.value();
        return new CompaniesBlock(
                false,
                null,
                data.companiesTotal(),
                data.companiesActive(),
                data.companiesLocked());
    }

    private JobsBlock toJobsBlock(Result<JobAdminStatsData> jobResult) {
        if (!jobResult.ok()) {
            return JobsBlock.degraded(jobResult.errorMessage());
        }
        JobAdminStatsData data = jobResult.value();
        return new JobsBlock(
                false,
                null,
                data.jobsTotal(),
                data.jobsDraft(),
                data.jobsPending(),
                data.jobsApproved(),
                data.jobsRejected(),
                data.jobsClosed(),
                data.jobsExpired());
    }

    private AiHealthBlock toAiHealthBlock(Result<AiStatsData> aiResult) {
        if (!aiResult.ok()) {
            return AiHealthBlock.degraded(aiResult.errorMessage());
        }
        AiStatsData data = aiResult.value();
        return new AiHealthBlock(
                false,
                null,
                data.activeProvider(),
                data.aiEnabled(),
                data.totalRequests(),
                data.okCount(),
                data.errorCount(),
                data.blockedCount(),
                data.fallbackCount(),
                data.fallbackRatePercent());
    }

    private String normalizeRange(String rangeRaw) {
        if (rangeRaw == null || rangeRaw.isBlank()) {
            return "week";
        }
        String normalized = rangeRaw.trim().toLowerCase(Locale.ROOT);
        if ("week".equals(normalized) || "month".equals(normalized)) {
            return normalized;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số range phải là 'week' hoặc 'month'");
    }

    private ZoneId resolveZoneId() {
        try {
            return ZoneId.of(properties.getTimezone());
        } catch (RuntimeException ex) {
            return ZoneId.of("Asia/Ho_Chi_Minh");
        }
    }

    private List<BucketRange> buildBucketRanges(LocalDate fromDate, LocalDate toDate, boolean isMonth) {
        List<BucketRange> buckets = new ArrayList<>();
        if (!isMonth) {
            LocalDate cursor = fromDate;
            while (!cursor.isAfter(toDate)) {
                buckets.add(new BucketRange(cursor, cursor, cursor.toString(), cursor.format(DAY_LABEL_FORMATTER)));
                cursor = cursor.plusDays(1);
            }
            return buckets;
        }
        // 30-day window grouped into 5 buckets of 6 days each
        LocalDate cursor = fromDate;
        while (!cursor.isAfter(toDate)) {
            LocalDate end = cursor.plusDays(5);
            if (end.isAfter(toDate)) {
                end = toDate;
            }
            String key = cursor + ".." + end;
            String label = cursor.format(DAY_LABEL_FORMATTER) + " - " + end.format(DAY_LABEL_FORMATTER);
            buckets.add(new BucketRange(cursor, end, key, label));
            cursor = end.plusDays(1);
        }
        return buckets;
    }

    private int findBucketIndex(List<BucketRange> ranges, LocalDate date) {
        for (int i = 0; i < ranges.size(); i++) {
            BucketRange range = ranges.get(i);
            if (!date.isBefore(range.start()) && !date.isAfter(range.end())) {
                return i;
            }
        }
        return -1;
    }

    private static double percentage(long part, long total) {
        if (total <= 0L) {
            return 0.0;
        }
        return Math.round((part * 10_000.0) / total) / 100.0;
    }

    private static String safeMessage(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.length() > 140 ? msg.substring(0, 140) : msg;
    }

    private record CacheEntry<T>(T value, Instant expiresAt) {
    }

    private record BucketRange(LocalDate start, LocalDate end, String key, String label) {
    }

    private record LocalBacklogData(long staleApplications, long overdueOffers) {
    }

    private record Result<T>(boolean ok, T value, String errorMessage) {
        static <T> Result<T> success(T value) {
            return new Result<>(true, value, null);
        }

        static <T> Result<T> failure(String errorMessage) {
            return new Result<>(false, null, errorMessage);
        }
    }
}
