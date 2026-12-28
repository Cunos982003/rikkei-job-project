package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.RecruitmentReportDtos.CompanyStatDto;
import com.example.recruitment_service.dto.RecruitmentReportDtos.DailyStatDto;
import com.example.recruitment_service.dto.RecruitmentReportDtos.FilterOptionDto;
import com.example.recruitment_service.dto.RecruitmentReportDtos.FunnelStepDto;
import com.example.recruitment_service.dto.RecruitmentReportDtos.JobStatDto;
import com.example.recruitment_service.dto.RecruitmentReportDtos.RecruitmentReportResponse;
import com.example.recruitment_service.dto.RecruitmentReportDtos.TotalsDto;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.ReportJobClient;
import com.example.recruitment_service.integration.ReportProfileClient;
import com.example.recruitment_service.security.UserPrincipal;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class RecruitmentReportService {

    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final List<RecruitmentStatus> FUNNEL_HISTORY_STATUSES = List.of(
            RecruitmentStatus.INTERVIEW,
            RecruitmentStatus.OFFER,
            RecruitmentStatus.HIRED);

    private final EntityManager entityManager;
    private final ReportJobClient reportJobClient;
    private final ReportProfileClient reportProfileClient;
    private JobServiceClient jobServiceClient;
    private PlatformTransactionManager transactionManager;

    public RecruitmentReportService(
            EntityManager entityManager,
            ReportJobClient reportJobClient,
            ReportProfileClient reportProfileClient) {
        this.entityManager = entityManager;
        this.reportJobClient = reportJobClient;
        this.reportProfileClient = reportProfileClient;
    }

    @Autowired(required = false)
    public void setJobServiceClient(JobServiceClient jobServiceClient) {
        this.jobServiceClient = jobServiceClient;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    public RecruitmentReportResponse getReport(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScopedMissingCompany) {
        return getReport(from, to, companyId, jobId, courseName, false, hrScopedMissingCompany, null);
    }

    public RecruitmentReportResponse getReport(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScoped,
            boolean hrScopedMissingCompany) {
        return getReport(from, to, companyId, jobId, courseName, hrScoped, hrScopedMissingCompany, null);
    }

    public RecruitmentReportResponse getReport(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScoped,
            boolean hrScopedMissingCompany,
            UUID actorUserId) {
        LocalDate effectiveTo = to != null ? to : LocalDate.now(REPORT_ZONE);
        LocalDate effectiveFrom = from != null ? from : effectiveTo.minusDays(30);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày bắt đầu không được lớn hơn ngày kết thúc");
        }
        if (ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1 > 365) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Khoảng thời gian báo cáo tối đa 365 ngày");
        }

        if (hrScopedMissingCompany) {
            return emptyReport(List.of());
        }

        // 0. Kiểm tra quyền ownerHrId đối với JD PRIVATE bên ngoài DB transaction
        Set<UUID> restrictedJobIds = Set.of();
        if (hrScoped && actorUserId != null && jobServiceClient != null) {
            if (jobId != null) {
                JobServiceClient.JobDetails job = jobServiceClient.getJobInternal(jobId);
                if (job != null && job.companyId() != null && (companyId == null || !companyId.equals(job.companyId()))) {
                    return emptyReport(List.of());
                }
                if (job != null && companyId != null && companyId.equals(job.companyId())) {
                    UserPrincipal hrPrincipal = new UserPrincipal(actorUserId, "HR", companyId, null);
                    JobServiceClient.verifyHrCanAccessJob(job, hrPrincipal);
                }
            } else {
                Set<UUID> found = jobServiceClient.findRestrictedPrivateJobIdsForHr(companyId, actorUserId);
                restrictedJobIds = found != null ? found : Set.of();
            }
        }
        Set<UUID> finalRestrictedJobIds = restrictedJobIds;
        Set<String> restrictedJobIdStrings = finalRestrictedJobIds.stream()
                .map(UUID::toString)
                .collect(Collectors.toSet());

        ZoneId dbZone = ZoneOffset.UTC;
        LocalDateTime fromTs = effectiveFrom.atStartOfDay(REPORT_ZONE)
                .withZoneSameInstant(dbZone)
                .toLocalDateTime();
        LocalDateTime toTs = effectiveTo.plusDays(1).atStartOfDay(REPORT_ZONE)
                .minusNanos(1)
                .withZoneSameInstant(dbZone)
                .toLocalDateTime();

        // 1. Lấy thống kê job_views và danh mục job/company từ job-service (ngoài DB transaction)
        ReportJobClient.JobViewsStats viewStats = reportJobClient.getJobViewsStats(effectiveFrom, effectiveTo, companyId, jobId);

        // 2 & 3. Truy vấn DB trong read-only TransactionTemplate ngắn để không giữ connection qua HTTP calls
        ReportDbRows dbRows = runInReadOnlyTx(() -> fetchReportDbRows(fromTs, toTs, companyId, jobId));
        List<Object[]> applicationRows = finalRestrictedJobIds.isEmpty()
                ? dbRows.applicationRows()
                : dbRows.applicationRows().stream()
                        .filter(row -> !(row[0] instanceof UUID jId && finalRestrictedJobIds.contains(jId)))
                        .toList();
        List<Object[]> historyRows = finalRestrictedJobIds.isEmpty()
                ? dbRows.historyRows()
                : dbRows.historyRows().stream()
                        .filter(row -> !(row[3] instanceof UUID jId && finalRestrictedJobIds.contains(jId)))
                        .toList();

        // 4. Lấy thông tin khoá học của ứng viên từ profile-service (ngoài DB transaction)
        Set<UUID> candidateIds = new LinkedHashSet<>();
        for (Object[] row : applicationRows) {
            if (row[2] instanceof UUID uid) candidateIds.add(uid);
        }
        for (Object[] row : historyRows) {
            if (row[5] instanceof UUID uid) candidateIds.add(uid);
        }
        ReportProfileClient.CandidateCoursesInfo coursesInfo = reportProfileClient.getCandidateCourses(
                new ArrayList<>(candidateIds));

        String normalizedCourse = courseName != null && !courseName.isBlank() ? courseName.trim() : null;

        // 5. Tổng hợp theo JD, Công ty và Ngày
        Map<UUID, JobAccumulator> jobMap = new LinkedHashMap<>();
        Map<UUID, CompanyAccumulator> companyMap = new LinkedHashMap<>();
        Map<String, DayAccumulator> dayMap = new TreeMap<>();

        long totalViews = 0L;
        boolean excludedRestrictedViews = false;
        if (normalizedCourse == null) {
            for (ReportJobClient.JobViewEntry entry : viewStats.byJob()) {
                if (entry.jobId() != null && finalRestrictedJobIds.contains(entry.jobId())) {
                    if (entry.views() > 0) {
                        excludedRestrictedViews = true;
                    }
                    continue;
                }
                totalViews += entry.views();
                JobAccumulator ja = jobMap.computeIfAbsent(entry.jobId(),
                        id -> new JobAccumulator(id, entry.jobTitle(), entry.companyId(), entry.companyName()));
                ja.views += entry.views();

                if (entry.companyId() != null) {
                    CompanyAccumulator ca = companyMap.computeIfAbsent(entry.companyId(),
                            id -> new CompanyAccumulator(id, entry.companyName()));
                    ca.views += entry.views();
                }
            }
            if (!excludedRestrictedViews) {
                for (ReportJobClient.DailyViewEntry dayView : viewStats.byDay()) {
                    if (dayView.date() != null && !dayView.date().isBlank()) {
                        dayMap.computeIfAbsent(dayView.date(), DayAccumulator::new).views += dayView.views();
                    }
                }
            }
        } else {
            // Vẫn giữ metadata tên JD/công ty để map ứng tuyển khi lọc theo courseName
            for (ReportJobClient.JobViewEntry entry : viewStats.byJob()) {
                if (entry.jobId() != null && finalRestrictedJobIds.contains(entry.jobId())) {
                    continue;
                }
                jobMap.computeIfAbsent(entry.jobId(),
                        id -> new JobAccumulator(id, entry.jobTitle(), entry.companyId(), entry.companyName()));
                if (entry.companyId() != null) {
                    companyMap.computeIfAbsent(entry.companyId(),
                            id -> new CompanyAccumulator(id, entry.companyName()));
                }
            }
        }

        long totalApplications = 0L;
        for (Object[] row : applicationRows) {
            UUID jId = (UUID) row[0];
            UUID cId = (UUID) row[1];
            UUID uId = (UUID) row[2];
            LocalDateTime createdAt = (LocalDateTime) row[3];

            if (!matchesCourse(uId, normalizedCourse, coursesInfo.userCourses())) {
                continue;
            }

            totalApplications++;
            if (jId != null) {
                JobAccumulator ja = jobMap.computeIfAbsent(jId,
                        id -> new JobAccumulator(id, fallbackJobTitle(id), cId, ""));
                if (ja.companyId == null && cId != null) ja.companyId = cId;
                ja.applications++;
            }
            if (cId != null) {
                CompanyAccumulator ca = companyMap.computeIfAbsent(cId,
                        id -> new CompanyAccumulator(id, fallbackCompanyName(id)));
                ca.applications++;
            }
            if (createdAt != null) {
                String dayKey = createdAt.atZone(dbZone).withZoneSameInstant(REPORT_ZONE).toLocalDate().format(DAY_FORMATTER);
                dayMap.computeIfAbsent(dayKey, DayAccumulator::new).applications++;
            }
        }

        Set<String> seenHistoryKeys = new HashSet<>();
        long totalInterviews = 0L;
        long totalOffers = 0L;
        long totalHires = 0L;

        for (Object[] row : historyRows) {
            UUID recId = (UUID) row[0];
            RecruitmentStatus toStatus = (RecruitmentStatus) row[1];
            LocalDateTime changedAt = (LocalDateTime) row[2];
            UUID jId = (UUID) row[3];
            UUID cId = (UUID) row[4];
            UUID uId = (UUID) row[5];

            if (recId == null || toStatus == null || !matchesCourse(uId, normalizedCourse, coursesInfo.userCourses())) {
                continue;
            }

            String dedupKey = recId + ":" + toStatus.name();
            if (!seenHistoryKeys.add(dedupKey)) {
                continue;
            }

            JobAccumulator ja = jId != null
                    ? jobMap.computeIfAbsent(jId,
                            id -> new JobAccumulator(id, fallbackJobTitle(id), cId, ""))
                    : null;
            CompanyAccumulator ca = cId != null
                    ? companyMap.computeIfAbsent(cId,
                            id -> new CompanyAccumulator(id, fallbackCompanyName(id)))
                    : null;
            DayAccumulator da = changedAt != null
                    ? dayMap.computeIfAbsent(
                            changedAt.atZone(dbZone).withZoneSameInstant(REPORT_ZONE).toLocalDate().format(DAY_FORMATTER),
                            DayAccumulator::new)
                    : null;

            switch (toStatus) {
                case INTERVIEW -> {
                    totalInterviews++;
                    if (ja != null) ja.interviews++;
                    if (ca != null) ca.interviews++;
                    if (da != null) da.interviews++;
                }
                case OFFER -> {
                    totalOffers++;
                    if (ja != null) ja.offers++;
                    if (ca != null) ca.offers++;
                    if (da != null) da.offers++;
                }
                case HIRED -> {
                    totalHires++;
                    if (ja != null) ja.hires++;
                    if (ca != null) ca.hires++;
                    if (da != null) da.hires++;
                }
                default -> {
                }
            }
        }

        enrichMissingJobAndCompanyNames(jobMap, companyMap);

        TotalsDto totals = new TotalsDto(totalViews, totalApplications, totalInterviews, totalOffers, totalHires);
        List<FunnelStepDto> funnel = buildFunnel(totals, normalizedCourse != null);

        List<JobStatDto> byJob = jobMap.values().stream()
                .filter(j -> j.hasActivity() || jobId != null)
                .map(JobAccumulator::toDto)
                .sorted(Comparator.comparingLong(JobStatDto::applications).reversed()
                        .thenComparingLong(JobStatDto::views).reversed()
                        .thenComparing(JobStatDto::jobTitle))
                .toList();

        List<CompanyStatDto> byCompany = companyMap.values().stream()
                .filter(CompanyAccumulator::hasActivity)
                .map(CompanyAccumulator::toDto)
                .sorted(Comparator.comparingLong(CompanyStatDto::applications).reversed()
                        .thenComparingLong(CompanyStatDto::views).reversed()
                        .thenComparing(CompanyStatDto::companyName))
                .toList();

        List<DailyStatDto> byDay = dayMap.values().stream()
                .map(DayAccumulator::toDto)
                .toList();

        List<FilterOptionDto> availableCompanies = !viewStats.availableCompanies().isEmpty()
                ? viewStats.availableCompanies().stream()
                        .filter(c -> !hrScoped || (companyId != null && companyId.toString().equals(c.id())))
                        .map(c -> new FilterOptionDto(c.id(), c.label()))
                        .toList()
                : companyMap.values().stream()
                        .filter(c -> !hrScoped || (companyId != null && companyId.equals(c.companyId)))
                        .map(c -> new FilterOptionDto(c.companyId.toString(), c.companyName))
                        .sorted(Comparator.comparing(FilterOptionDto::label))
                        .toList();

        List<FilterOptionDto> availableJobs = !viewStats.availableJobs().isEmpty()
                ? viewStats.availableJobs().stream()
                        .filter(j -> !restrictedJobIdStrings.contains(j.id()))
                        .map(j -> new FilterOptionDto(j.id(), j.label()))
                        .toList()
                : jobMap.values().stream()
                        .map(j -> new FilterOptionDto(j.jobId.toString(), j.jobTitle))
                        .sorted(Comparator.comparing(FilterOptionDto::label))
                        .toList();

        List<String> warnings = new ArrayList<>();
        if (viewStats.warning() != null && !viewStats.warning().isBlank()) {
            warnings.add(viewStats.warning());
        }
        if (coursesInfo.warning() != null && !coursesInfo.warning().isBlank()) {
            warnings.add(coursesInfo.warning());
        }

        return new RecruitmentReportResponse(
                totals,
                funnel,
                byJob,
                byCompany,
                byDay,
                availableCompanies,
                availableJobs,
                hrScoped ? List.of() : coursesInfo.courses(),
                warnings);
    }

    public byte[] exportReportExcel(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScopedMissingCompany) {
        return exportReportExcel(from, to, companyId, jobId, courseName, false, hrScopedMissingCompany, null);
    }

    public byte[] exportReportExcel(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScoped,
            boolean hrScopedMissingCompany) {
        return exportReportExcel(from, to, companyId, jobId, courseName, hrScoped, hrScopedMissingCompany, null);
    }

    public byte[] exportReportExcel(
            LocalDate from,
            LocalDate to,
            UUID companyId,
            UUID jobId,
            String courseName,
            boolean hrScoped,
            boolean hrScopedMissingCompany,
            UUID actorUserId) {
        RecruitmentReportResponse report = getReport(
                from, to, companyId, jobId, courseName, hrScoped, hrScopedMissingCompany, actorUserId);

        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            writeOverviewSheet(workbook.createSheet("Tổng quan"), headerStyle, report);
            writeByJobSheet(workbook.createSheet("Theo JD"), headerStyle, report.byJob());
            writeByCompanySheet(workbook.createSheet("Theo doanh nghiệp"), headerStyle, report.byCompany());

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Không thể tạo file Excel báo cáo tuyển dụng", ex);
        }
    }

    private ReportDbRows fetchReportDbRows(
            LocalDateTime fromTs,
            LocalDateTime toTs,
            UUID companyId,
            UUID jobId) {
        // Truy vấn applications (tính theo recruitments.created_at) - dựng JPQL động để tránh lỗi bind NULL UUID trên PostgreSQL
        StringBuilder appJpql = new StringBuilder("""
                SELECT r.job_id, r.company_id, r.user_id, r.created_at
                FROM Recruitment r
                WHERE r.created_at >= :fromTs
                  AND r.created_at <= :toTs
                """);
        if (companyId != null) {
            appJpql.append(" AND r.company_id = :companyId");
        }
        if (jobId != null) {
            appJpql.append(" AND r.job_id = :jobId");
        }
        TypedQuery<Object[]> appQuery = entityManager.createQuery(appJpql.toString(), Object[].class)
                .setParameter("fromTs", fromTs)
                .setParameter("toTs", toTs);
        if (companyId != null) {
            appQuery.setParameter("companyId", companyId);
        }
        if (jobId != null) {
            appQuery.setParameter("jobId", jobId);
        }
        List<Object[]> applicationRows = appQuery.getResultList();

        // Truy vấn chuyển trạng thái INTERVIEW / OFFER / HIRED (tính theo recruitment_status_history.created_at)
        StringBuilder histJpql = new StringBuilder("""
                SELECT h.recruitment_id, h.to_status, h.created_at, r.job_id, r.company_id, r.user_id
                FROM RecruitmentStatusHistory h
                JOIN Recruitment r ON r.id = h.recruitment_id
                WHERE h.to_status IN :statuses
                  AND h.created_at >= :fromTs
                  AND h.created_at <= :toTs
                """);
        if (companyId != null) {
            histJpql.append(" AND r.company_id = :companyId");
        }
        if (jobId != null) {
            histJpql.append(" AND r.job_id = :jobId");
        }
        TypedQuery<Object[]> histQuery = entityManager.createQuery(histJpql.toString(), Object[].class)
                .setParameter("statuses", FUNNEL_HISTORY_STATUSES)
                .setParameter("fromTs", fromTs)
                .setParameter("toTs", toTs);
        if (companyId != null) {
            histQuery.setParameter("companyId", companyId);
        }
        if (jobId != null) {
            histQuery.setParameter("jobId", jobId);
        }
        List<Object[]> historyRows = histQuery.getResultList();
        return new ReportDbRows(applicationRows, historyRows);
    }

    private <T> T runInReadOnlyTx(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(true);
        return template.execute(status -> action.get());
    }

    private record ReportDbRows(List<Object[]> applicationRows, List<Object[]> historyRows) {
    }

    private static void writeOverviewSheet(Sheet sheet, CellStyle headerStyle, RecruitmentReportResponse report) {
        Row header = sheet.createRow(0);
        String[] cols = {"Bước phễu", "Số lượng", "Tỷ lệ chuyển đổi (%)"};
        for (int i = 0; i < cols.length; i++) {
            var cell = header.createCell(i);
            cell.setCellValue(cols[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowIdx = 1;
        for (FunnelStepDto step : report.funnel()) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(step.step());
            row.createCell(1).setCellValue(step.count());
            row.createCell(2).setCellValue(step.rate());
        }
        autoSizeColumns(sheet, cols.length);
    }

    private static void writeByJobSheet(Sheet sheet, CellStyle headerStyle, List<JobStatDto> jobs) {
        Row header = sheet.createRow(0);
        String[] cols = {"Tên JD", "Doanh nghiệp", "Lượt xem", "Ứng tuyển", "Phỏng vấn", "Offer", "Nhận việc"};
        for (int i = 0; i < cols.length; i++) {
            var cell = header.createCell(i);
            cell.setCellValue(cols[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowIdx = 1;
        for (JobStatDto job : jobs) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(job.jobTitle());
            row.createCell(1).setCellValue(job.companyName());
            row.createCell(2).setCellValue(job.views());
            row.createCell(3).setCellValue(job.applications());
            row.createCell(4).setCellValue(job.interviews());
            row.createCell(5).setCellValue(job.offers());
            row.createCell(6).setCellValue(job.hires());
        }
        autoSizeColumns(sheet, cols.length);
    }

    private static void writeByCompanySheet(Sheet sheet, CellStyle headerStyle, List<CompanyStatDto> companies) {
        Row header = sheet.createRow(0);
        String[] cols = {"Doanh nghiệp", "Lượt xem", "Ứng tuyển", "Phỏng vấn", "Offer", "Nhận việc"};
        for (int i = 0; i < cols.length; i++) {
            var cell = header.createCell(i);
            cell.setCellValue(cols[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowIdx = 1;
        for (CompanyStatDto company : companies) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(company.companyName());
            row.createCell(1).setCellValue(company.views());
            row.createCell(2).setCellValue(company.applications());
            row.createCell(3).setCellValue(company.interviews());
            row.createCell(4).setCellValue(company.offers());
            row.createCell(5).setCellValue(company.hires());
        }
        autoSizeColumns(sheet, cols.length);
    }

    private static void autoSizeColumns(Sheet sheet, int count) {
        for (int i = 0; i < count; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    private static boolean matchesCourse(UUID userId, String normalizedCourse, Map<UUID, String> userCourses) {
        if (normalizedCourse == null) {
            return true;
        }
        if (userId == null) {
            return false;
        }
        String course = userCourses.get(userId);
        return course != null && normalizedCourse.equalsIgnoreCase(course.trim());
    }

    private void enrichMissingJobAndCompanyNames(
            Map<UUID, JobAccumulator> jobMap,
            Map<UUID, CompanyAccumulator> companyMap) {
        Set<UUID> missingJobIds = new LinkedHashSet<>();
        for (JobAccumulator ja : jobMap.values()) {
            if ((ja.hasActivity() || !ja.jobTitle.startsWith("JD #"))
                    && (ja.jobTitle.startsWith("JD #") || ja.companyName.isBlank())) {
                missingJobIds.add(ja.jobId);
            }
        }
        if (!missingJobIds.isEmpty()) {
            Map<UUID, ReportJobClient.JobMetadata> fallback = reportJobClient.fetchJobMetadataFallback(missingJobIds);
            if (fallback != null) {
                for (JobAccumulator ja : jobMap.values()) {
                    ReportJobClient.JobMetadata meta = fallback.get(ja.jobId);
                    if (meta == null) continue;
                    if (ja.jobTitle.startsWith("JD #") && !meta.jobTitle().isBlank()) {
                        ja.jobTitle = meta.jobTitle();
                    }
                    if (ja.companyId == null && meta.companyId() != null) {
                        ja.companyId = meta.companyId();
                    }
                    if (ja.companyName.isBlank() && !meta.companyName().isBlank()) {
                        ja.companyName = meta.companyName();
                    }
                    if (ja.companyId != null && !meta.companyName().isBlank()) {
                        CompanyAccumulator ca = companyMap.get(ja.companyId);
                        if (ca != null && ca.companyName.startsWith("Doanh nghiệp #")) {
                            ca.companyName = meta.companyName();
                        }
                    }
                }
            }
        }
        // Liên kết chéo tên công ty từ companyMap nếu jobMap thiếu tên doanh nghiệp
        for (JobAccumulator ja : jobMap.values()) {
            if (ja.companyName.isBlank() && ja.companyId != null) {
                CompanyAccumulator ca = companyMap.get(ja.companyId);
                if (ca != null && !ca.companyName.isBlank()) {
                    ja.companyName = ca.companyName;
                }
            }
        }
    }

    private static String fallbackJobTitle(UUID id) {
        String s = id.toString();
        return "JD #" + s.substring(0, 4) + "…" + s.substring(s.length() - 4);
    }

    private static String fallbackCompanyName(UUID id) {
        String s = id.toString();
        return "Doanh nghiệp #" + s.substring(0, 4) + "…" + s.substring(s.length() - 4);
    }

    private static List<FunnelStepDto> buildFunnel(TotalsDto totals, boolean courseFiltered) {
        double applicationRate = (courseFiltered && totals.views() == 0 && totals.applications() > 0)
                ? 100.0
                : calcRate(totals.applications(), totals.views());
        return List.of(
                new FunnelStepDto("Xem JD", totals.views(), totals.views() > 0 ? 100.0 : 0.0),
                new FunnelStepDto("Ứng tuyển", totals.applications(), applicationRate),
                new FunnelStepDto("Phỏng vấn", totals.interviews(), calcRate(totals.interviews(), totals.applications())),
                new FunnelStepDto("Offer", totals.offers(), calcRate(totals.offers(), totals.interviews())),
                new FunnelStepDto("Nhận việc", totals.hires(), calcRate(totals.hires(), totals.offers())));
    }

    private static double calcRate(long count, long prevCount) {
        if (prevCount <= 0) {
            return 0.0;
        }
        return Math.round((count * 1000.0) / prevCount) / 10.0;
    }

    private static RecruitmentReportResponse emptyReport(List<String> courses) {
        TotalsDto zeros = new TotalsDto(0, 0, 0, 0, 0);
        return new RecruitmentReportResponse(
                zeros,
                buildFunnel(zeros, false),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                courses,
                List.of());
    }

    private static final class JobAccumulator {
        final UUID jobId;
        String jobTitle;
        UUID companyId;
        String companyName;
        long views;
        long applications;
        long interviews;
        long offers;
        long hires;

        JobAccumulator(UUID jobId, String jobTitle, UUID companyId, String companyName) {
            this.jobId = jobId;
            this.jobTitle = jobTitle;
            this.companyId = companyId;
            this.companyName = companyName != null ? companyName : "";
        }

        boolean hasActivity() {
            return views > 0 || applications > 0 || interviews > 0 || offers > 0 || hires > 0;
        }

        JobStatDto toDto() {
            return new JobStatDto(jobId, jobTitle, companyId, companyName, views, applications, interviews, offers, hires);
        }
    }

    private static final class CompanyAccumulator {
        final UUID companyId;
        String companyName;
        long views;
        long applications;
        long interviews;
        long offers;
        long hires;

        CompanyAccumulator(UUID companyId, String companyName) {
            this.companyId = companyId;
            this.companyName = companyName != null ? companyName : "";
        }

        boolean hasActivity() {
            return views > 0 || applications > 0 || interviews > 0 || offers > 0 || hires > 0;
        }

        CompanyStatDto toDto() {
            return new CompanyStatDto(companyId, companyName, views, applications, interviews, offers, hires);
        }
    }

    private static final class DayAccumulator {
        final String date;
        long views;
        long applications;
        long interviews;
        long offers;
        long hires;

        DayAccumulator(String date) {
            this.date = date;
        }

        DailyStatDto toDto() {
            return new DailyStatDto(date, views, applications, interviews, offers, hires);
        }
    }
}
