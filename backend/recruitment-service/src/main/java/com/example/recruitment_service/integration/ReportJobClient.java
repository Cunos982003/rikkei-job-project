package com.example.recruitment_service.integration;

import com.fasterxml.jackson.databind.JsonNode;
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
            JsonNode root = spec.retrieve().body(JsonNode.class);
            JsonNode data = root != null && root.has("data") ? root.get("data") : root;
            if (data == null || data.isNull()) {
                return JobViewsStats.empty();
            }

            long totalViews = data.path("totalViews").asLong(0L);
            List<JobViewEntry> byJob = new ArrayList<>();
            for (JsonNode item : data.path("byJob")) {
                UUID jId = parseUuid(item.path("jobId").asText(null));
                if (jId == null) continue;
                String jTitle = item.path("jobTitle").asText("");
                UUID cId = parseUuid(item.path("companyId").asText(null));
                String cName = item.path("companyName").asText("");
                long views = item.path("views").asLong(0L);
                byJob.add(new JobViewEntry(jId, jTitle, cId, cName, views));
            }
            List<CompanyViewEntry> byCompany = new ArrayList<>();
            for (JsonNode item : data.path("byCompany")) {
                UUID cId = parseUuid(item.path("companyId").asText(null));
                if (cId == null) continue;
                String cName = item.path("companyName").asText("");
                long views = item.path("views").asLong(0L);
                byCompany.add(new CompanyViewEntry(cId, cName, views));
            }
            List<DailyViewEntry> byDay = new ArrayList<>();
            for (JsonNode item : data.path("byDay")) {
                String date = item.path("date").asText("").trim();
                if (!date.isEmpty()) {
                    byDay.add(new DailyViewEntry(date, item.path("views").asLong(0L)));
                }
            }
            List<OptionEntry> availableCompanies = parseOptions(data.path("availableCompanies"));
            List<OptionEntry> availableJobs = parseOptions(data.path("availableJobs"));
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
            JsonNode listRoot = restClient.get()
                    .uri(uri -> uri.path("/jobs").queryParam("page", 0).queryParam("size", 200).build())
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode items = listRoot != null ? listRoot.path("data").path("items") : null;
            if (items != null && items.isArray()) {
                for (JsonNode item : items) {
                    UUID jId = parseUuid(item.path("id").asText(null));
                    if (jId == null) continue;
                    String title = item.path("title").asText("").trim();
                    UUID cId = parseUuid(item.path("companyId").asText(null));
                    String cName = item.path("companyName").asText("").trim();
                    result.put(jId, new JobMetadata(jId, title, cId, cName));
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
                JsonNode detailRoot = restClient.get()
                        .uri("/jobs/{jobId}", jobId)
                        .retrieve()
                        .body(JsonNode.class);
                JsonNode data = detailRoot != null && detailRoot.has("data") ? detailRoot.get("data") : detailRoot;
                if (data != null && !data.isNull()) {
                    String title = data.path("title").asText("").trim();
                    UUID cId = parseUuid(data.path("companyId").asText(null));
                    String cName = data.path("companyName").asText("").trim();
                    if (!title.isEmpty() || !cName.isEmpty()) {
                        result.put(jobId, new JobMetadata(jobId, title, cId, cName));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return result;
    }

    public record JobMetadata(UUID jobId, String jobTitle, UUID companyId, String companyName) {
    }

    private static List<OptionEntry> parseOptions(JsonNode arrayNode) {
        List<OptionEntry> options = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            String id = item.path("id").asText("").trim();
            String label = item.path("label").asText("").trim();
            if (!id.isEmpty()) {
                options.add(new OptionEntry(id, label.isEmpty() ? id : label));
            }
        }
        return options;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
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
