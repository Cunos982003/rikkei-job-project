package com.example.recruitment_service.integration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ReportJobClient {

    private static final Logger log = LoggerFactory.getLogger(ReportJobClient.class);

    private final RestClient restClient;
    private final String jobServiceUrl;
    private final String jobViewsStatsPath;
    private final String internalServiceToken;

    @Autowired
    public ReportJobClient(
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl,
            @Value("${app.integrations.job-views-stats-path:/internal/job-views/stats}") String jobViewsStatsPath,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jobServiceUrl = jobServiceUrl;
        this.jobViewsStatsPath = jobViewsStatsPath;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(jobServiceUrl)
                .build();
    }

    public JobViewsStats getJobViewsStats(LocalDate from, LocalDate to, UUID companyId, UUID jobId) {
        try {
            UriComponentsBuilder uri = UriComponentsBuilder.fromPath(jobViewsStatsPath);
            if (from != null) uri.queryParam("from", from);
            if (to != null) uri.queryParam("to", to);
            if (companyId != null) uri.queryParam("companyId", companyId);
            if (jobId != null) uri.queryParam("jobId", jobId);

            RestClient.RequestHeadersSpec<?> spec = restClient.get().uri(uri.toUriString());
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            JobViewsEnvelope root = spec.retrieve().body(JobViewsEnvelope.class);
            JobViewsPayload data = root != null ? root.data() : null;
            if (data == null) {
                return JobViewsStats.empty();
            }

            long totalViews = data.totalViews() != null ? data.totalViews() : 0L;
            List<JobViewEntry> byJob = new ArrayList<>();
            if (data.byJob() != null) {
                for (JobViewPayload item : data.byJob()) {
                    if (item == null || item.jobId() == null) continue;
                    byJob.add(new JobViewEntry(
                            item.jobId(),
                            safeText(item.jobTitle()),
                            item.companyId(),
                            safeText(item.companyName()),
                            item.views() != null ? item.views() : 0L));
                }
            }
            List<CompanyViewEntry> byCompany = new ArrayList<>();
            if (data.byCompany() != null) {
                for (CompanyViewPayload item : data.byCompany()) {
                    if (item == null || item.companyId() == null) continue;
                    byCompany.add(new CompanyViewEntry(
                            item.companyId(),
                            safeText(item.companyName()),
                            item.views() != null ? item.views() : 0L));
                }
            }
            List<DailyViewEntry> byDay = new ArrayList<>();
            if (data.byDay() != null) {
                for (DailyViewPayload item : data.byDay()) {
                    String date = item != null ? safeText(item.date()) : "";
                    if (!date.isEmpty()) {
                        byDay.add(new DailyViewEntry(date, item.views() != null ? item.views() : 0L));
                    }
                }
            }
            List<OptionEntry> availableCompanies = toOptionEntries(data.availableCompanies());
            List<OptionEntry> availableJobs = toOptionEntries(data.availableJobs());
            return new JobViewsStats(totalViews, byJob, byCompany, byDay, availableCompanies, availableJobs, null);
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("job-service ({}) chưa có endpoint {}: {}", jobServiceUrl, jobViewsStatsPath, ex.getMessage());
            return JobViewsStats.withWarning(
                    "job-service (" + jobServiceUrl + ") chưa cập nhật endpoint thống kê lượt xem (HTTP 404). Số liệu lượt xem đang tạm hiển thị 0.");
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            log.error("Lỗi xác thực nội bộ khi gọi job-service ({}): {}", ex.getStatusCode(), ex.getMessage());
            return JobViewsStats.withWarning(
                    "Không thể xác thực nội bộ với job-service (kiểm tra INTERNAL_SERVICE_TOKEN). Số liệu lượt xem đang tạm hiển thị 0.");
        } catch (HttpClientErrorException ex) {
            log.warn("job-service trả lỗi {}: {}", ex.getStatusCode(), ex.getMessage());
            return JobViewsStats.withWarning(
                    "job-service trả lỗi HTTP " + ex.getStatusCode().value() + " khi lấy lượt xem JD. Số liệu lượt xem đang tạm hiển thị 0.");
        } catch (Exception ex) {
            log.warn("Không thể lấy thống kê job_views từ job-service ({}): {}", jobServiceUrl, ex.getMessage());
            return JobViewsStats.withWarning(
                    "Không thể kết nối job-service (" + jobServiceUrl + ") để lấy lượt xem JD. Số liệu lượt xem đang tạm hiển thị 0.");
        }
    }

    /**
     * Fallback lấy tên JD & tên doanh nghiệp từ endpoint public của job-service
     * trong trường hợp endpoint internal /job-views/stats chưa được cập nhật (404) hoặc thiếu một số JD.
     */
    public Map<UUID, JobMetadata> fetchJobMetadataFallback(Collection<UUID> missingJobIds) {
        Map<UUID, JobMetadata> result = new LinkedHashMap<>();
        if (missingJobIds == null || missingJobIds.isEmpty()) {
            return result;
        }
        try {
            JobListEnvelope listRoot = restClient.get()
                    .uri(uri -> uri.path("/jobs").queryParam("page", 0).queryParam("size", 200).build())
                    .retrieve()
                    .body(JobListEnvelope.class);
            List<JobItemPayload> items = listRoot != null && listRoot.data() != null ? listRoot.data().items() : null;
            if (items != null) {
                for (JobItemPayload item : items) {
                    if (item == null || item.id() == null) continue;
                    result.put(item.id(), new JobMetadata(
                            item.id(),
                            safeText(item.title()),
                            item.companyId(),
                            safeText(item.companyName())));
                }
            }
        } catch (Exception ex) {
            log.debug("Fallback GET /jobs từ job-service thất bại: {}", ex.getMessage());
            return result;
        }

        // Bổ sung các JD đóng/hết hạn không nằm trong danh sách public /jobs
        for (UUID jobId : missingJobIds) {
            if (jobId == null || result.containsKey(jobId)) {
                continue;
            }
            try {
                JobDetailEnvelope detailRoot = restClient.get()
                        .uri("/jobs/{jobId}", jobId)
                        .retrieve()
                        .body(JobDetailEnvelope.class);
                JobItemPayload data = detailRoot != null ? detailRoot.data() : null;
                if (data != null) {
                    String title = safeText(data.title());
                    String cName = safeText(data.companyName());
                    if (!title.isEmpty() || !cName.isEmpty()) {
                        result.put(jobId, new JobMetadata(jobId, title, data.companyId(), cName));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return result;
    }

    public record JobMetadata(UUID jobId, String jobTitle, UUID companyId, String companyName) {
    }

    private static List<OptionEntry> toOptionEntries(List<OptionPayload> items) {
        List<OptionEntry> options = new ArrayList<>();
        if (items == null) {
            return options;
        }
        for (OptionPayload item : items) {
            if (item == null) continue;
            String id = safeText(item.id());
            String label = safeText(item.label());
            if (!id.isEmpty()) {
                options.add(new OptionEntry(id, label.isEmpty() ? id : label));
            }
        }
        return options;
    }

    private static String safeText(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private record JobViewsEnvelope(JobViewsPayload data) {
    }

    private record JobViewsPayload(
            Long totalViews,
            List<JobViewPayload> byJob,
            List<CompanyViewPayload> byCompany,
            List<DailyViewPayload> byDay,
            List<OptionPayload> availableCompanies,
            List<OptionPayload> availableJobs) {
    }

    private record JobViewPayload(UUID jobId, String jobTitle, UUID companyId, String companyName, Long views) {
    }

    private record CompanyViewPayload(UUID companyId, String companyName, Long views) {
    }

    private record DailyViewPayload(String date, Long views) {
    }

    private record OptionPayload(String id, String label) {
    }

    private record JobListEnvelope(JobPagePayload data) {
    }

    private record JobPagePayload(List<JobItemPayload> items) {
    }

    private record JobDetailEnvelope(JobItemPayload data) {
    }

    private record JobItemPayload(UUID id, String title, UUID companyId, String companyName) {
    }

    public record JobViewsStats(
            long totalViews,
            List<JobViewEntry> byJob,
            List<CompanyViewEntry> byCompany,
            List<DailyViewEntry> byDay,
            List<OptionEntry> availableCompanies,
            List<OptionEntry> availableJobs,
            String warning) {
        public JobViewsStats(long totalViews, List<JobViewEntry> byJob, List<CompanyViewEntry> byCompany) {
            this(totalViews, byJob, byCompany, List.of(), List.of(), List.of(), null);
        }

        public static JobViewsStats empty() {
            return new JobViewsStats(0L, List.of(), List.of(), List.of(), List.of(), List.of(), null);
        }

        public static JobViewsStats withWarning(String warning) {
            return new JobViewsStats(0L, List.of(), List.of(), List.of(), List.of(), List.of(), warning);
        }
    }

    public record JobViewEntry(UUID jobId, String jobTitle, UUID companyId, String companyName, long views) {
    }

    public record CompanyViewEntry(UUID companyId, String companyName, long views) {
    }

    public record DailyViewEntry(String date, long views) {
    }

    public record OptionEntry(String id, String label) {
    }
}
