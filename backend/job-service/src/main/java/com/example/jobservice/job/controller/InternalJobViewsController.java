package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.job.domain.JobViewRepository;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
/**
 * Internal endpoint phục vụ báo cáo tuyển dụng UT-05 (tổng hợp lượt xem job_views theo JD và doanh nghiệp).
 */
@RestController
public class InternalJobViewsController {

    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final JobViewRepository jobViewRepository;
    private final String internalServiceToken;

    public InternalJobViewsController(
            JobViewRepository jobViewRepository,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jobViewRepository = jobViewRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Operation(summary = "Lấy tin tuyển dụng (JD) lượt xem thống kê (nội bộ)")
    @GetMapping({"/internal/job-views/stats", "/api/v1/jobs/internal/job-views/stats"})
    public ResponseEntity<ApiResponse<JobViewsStatsResponse>> getJobViewsStats(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) UUID jobId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        boolean validInternalToken = hasValidInternalToken(requestToken);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UserPrincipal principal = (auth != null && auth.getPrincipal() instanceof UserPrincipal p) ? p : null;
        String role = principal != null && principal.getRole() != null ? principal.getRole() : "";
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }
        boolean isStaffOrAdmin = "ADMIN".equalsIgnoreCase(role) || "STAFF".equalsIgnoreCase(role);
        boolean isHr = "HR".equalsIgnoreCase(role);

        if (!validInternalToken && !isStaffOrAdmin && !isHr) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ", null));
        }

        UUID effectiveCompanyId = companyId;
        boolean hrScoped = isHr && !validInternalToken && !isStaffOrAdmin;
        if (hrScoped) {
            if (principal.getCompanyId() == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Tài khoản HR chưa được liên kết với doanh nghiệp", null));
            }
            effectiveCompanyId = principal.getCompanyId();
        }

        OffsetDateTime fromTs = from != null
                ? from.atStartOfDay(REPORT_ZONE).toOffsetDateTime()
                : null;
        OffsetDateTime toTs = to != null
                ? to.plusDays(1).atStartOfDay(REPORT_ZONE).minusNanos(1).toOffsetDateTime()
                : null;

        List<Object[]> rows = jobViewRepository.aggregateJobViews(fromTs, toTs, effectiveCompanyId, jobId);
        long totalViews = 0L;
        List<JobViewItem> byJob = new ArrayList<>();
        Map<UUID, CompanyViewAccumulator> companyMap = new LinkedHashMap<>();

        for (Object[] row : rows) {
            UUID jId = (UUID) row[0];
            String jTitle = row[1] != null ? row[1].toString() : "";
            UUID cId = (UUID) row[2];
            String cName = row[3] != null ? row[3].toString() : "";
            long views = row[4] instanceof Number n ? n.longValue() : 0L;

            totalViews += views;
            byJob.add(new JobViewItem(jId, jTitle, cId, cName, views));

            if (cId != null) {
                companyMap.computeIfAbsent(cId, id -> new CompanyViewAccumulator(id, cName))
                        .addViews(views);
            }
        }

        List<CompanyViewItem> byCompany = companyMap.values().stream()
                .map(CompanyViewAccumulator::toItem)
                .toList();

        Map<LocalDate, Long> dailyCounts = new TreeMap<>();
        java.time.ZoneId dbZone = java.time.ZoneId.systemDefault();
        for (Object[] row : jobViewRepository.aggregateHourlyJobViews(fromTs, toTs, effectiveCompanyId, jobId)) {
            if (row == null || row.length < 5 || row[0] == null || row[1] == null || row[2] == null || row[3] == null) {
                continue;
            }
            int year = ((Number) row[0]).intValue();
            int month = ((Number) row[1]).intValue();
            int dayOfMonth = ((Number) row[2]).intValue();
            int hour = ((Number) row[3]).intValue();
            long count = row[4] instanceof Number n ? n.longValue() : 0L;
            if (count <= 0L) {
                continue;
            }
            LocalDate day = java.time.ZonedDateTime.of(year, month, dayOfMonth, hour, 0, 0, 0, dbZone)
                    .withZoneSameInstant(REPORT_ZONE)
                    .toLocalDate();
            dailyCounts.merge(day, count, Long::sum);
        }
        List<DailyViewItem> byDay = dailyCounts.entrySet().stream()
                .map(e -> new DailyViewItem(e.getKey().toString(), e.getValue()))
                .toList();

        UUID scopedCompanyId = hrScoped ? effectiveCompanyId : null;
        List<OptionItem> availableCompanies = jobViewRepository.findCompanyOptions().stream()
                .filter(row -> row[0] != null)
                .filter(row -> scopedCompanyId == null || scopedCompanyId.toString().equals(row[0].toString()))
                .map(row -> new OptionItem(row[0].toString(), row[1] != null ? row[1].toString() : ""))
                .toList();

        List<OptionItem> availableJobs = jobViewRepository.findJobOptions(effectiveCompanyId).stream()
                .filter(row -> row[0] != null)
                .map(row -> new OptionItem(row[0].toString(), row[1] != null ? row[1].toString() : ""))
                .toList();

        return ResponseEntity.ok(ApiResponse.success(
                "Thống kê lượt xem tin tuyển dụng",
                new JobViewsStatsResponse(totalViews, byJob, byCompany, byDay, availableCompanies, availableJobs)));
    }

    private boolean hasValidInternalToken(String requestToken) {
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    public record JobViewsStatsResponse(
            long totalViews,
            List<JobViewItem> byJob,
            List<CompanyViewItem> byCompany,
            List<DailyViewItem> byDay,
            List<OptionItem> availableCompanies,
            List<OptionItem> availableJobs) {
    }

    public record DailyViewItem(
            String date,
            long views) {
    }

    public record OptionItem(
            String id,
            String label) {
    }

    public record JobViewItem(
            UUID jobId,
            String jobTitle,
            UUID companyId,
            String companyName,
            long views) {
    }

    public record CompanyViewItem(
            UUID companyId,
            String companyName,
            long views) {
    }

    private static final class CompanyViewAccumulator {
        private final UUID companyId;
        private final String companyName;
        private long views;

        private CompanyViewAccumulator(UUID companyId, String companyName) {
            this.companyId = companyId;
            this.companyName = companyName;
        }

        private void addViews(long count) {
            this.views += count;
        }

        private CompanyViewItem toItem() {
            return new CompanyViewItem(companyId, companyName, views);
        }
    }
}
