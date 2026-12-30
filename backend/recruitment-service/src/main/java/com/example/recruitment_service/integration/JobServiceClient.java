package com.example.recruitment_service.integration;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.example.recruitment_service.security.UserPrincipal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.example.recruitment_service.exception.ApiException;

@Component
public class JobServiceClient {
    private static final String CLIENT_NAME = "job-service";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String AUTHORIZATION_HEADER = "Authorization";

    private final RestClient restClient;
    private final String jobPath;
    private final UpstreamResilienceSupport resilience;
    private String internalServiceToken = "";

    @Autowired(required = false)
    public void setInternalServiceToken(
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Autowired
    public JobServiceClient(
            @Value("${app.integrations.job-service-url}") String baseUrl,
            @Value("${app.integrations.job-details-path:/jobs/{jobId}}") String jobPath,
            UpstreamResilienceSupport resilience) {
        this(baseUrl, jobPath, UpstreamResilienceSupport.defaultRestClientBuilder(), resilience);
    }

    JobServiceClient(String baseUrl, String jobPath, RestClient.Builder builder, UpstreamResilienceSupport resilience) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.jobPath = jobPath;
        this.resilience = resilience;
    }

    public JobDetails getJob(UUID jobId, String userId, String userRole) {
        return getJob(jobId, userId, userRole, null);
    }

    public JobDetails getJob(UUID jobId, String userId, String userRole, String authorization) {
        return resilience.execute(
                CLIENT_NAME,
                () -> fetchJob(jobId, userId, userRole, authorization),
                () -> new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE"));
    }

    /**
     * Fetch job metadata via internal endpoint without incrementing job_views and with hrEmails populated (X2-02).
     * Fail-closed: propagates 503 SERVICE_UNAVAILABLE for positive forward state transitions.
     */
    public JobDetails getJobInternal(UUID jobId) {
        if (!StringUtils.hasText(internalServiceToken)) {
            return getJob(jobId, null, "ADMIN", null);
        }
        return resilience.execute(
                CLIENT_NAME,
                () -> fetchJobInternal(jobId),
                () -> new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE"));
    }

    /**
     * Fail-open variant for read-adjacent or defensive/cancellation checks (e.g. withdraw, declineOffer,
     * room access, confirmation checks): invokes {@link #getJobInternal(UUID)} and returns null on
     * 404/503 or connectivity failures. Implemented static so Mockito stubs on getJobInternal work cleanly.
     */
    public static JobDetails getJobInternalFailOpen(JobServiceClient client, UUID jobId) {
        if (client == null || jobId == null) {
            return null;
        }
        try {
            return client.getJobInternal(jobId);
        } catch (ApiException ex) {
            if (ex.getStatus() == HttpStatus.NOT_FOUND || ex.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                return null;
            }
            throw ex;
        } catch (Exception ex) {
            return null;
        }
    }

    private JobDetails fetchJobInternal(UUID jobId) {
        try {
            JobServiceResponse response = restClient.get()
                    .uri("/api/v1/jobs/internal/{jobId}", jobId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(JobServiceResponse.class);
            if (response == null || response.data() == null) {
                throw new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE");
            }
            return response.data();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Job not found");
            }
            if (exception.getStatusCode().is4xxClientError()) {
                HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
                String detail = exception.getResponseBodyAsString();
                String message = "Job request rejected by job-service";
                if (StringUtils.hasText(detail)) {
                    try {
                        com.fasterxml.jackson.databind.JsonNode root =
                                new com.fasterxml.jackson.databind.ObjectMapper().readTree(detail);
                        if (root.hasNonNull("message") && StringUtils.hasText(root.get("message").asText())) {
                            message = root.get("message").asText();
                        }
                    } catch (Exception ignored) {
                    }
                }
                throw new ApiException(status != null ? status : HttpStatus.BAD_REQUEST, message);
            }
            throw exception;
        }
    }

    private JobDetails fetchJob(UUID jobId, String userId, String userRole, String authorization) {
        try {
            var requestBuilder = restClient.get()
                    .uri(jobPath, jobId);
            if (userId != null) {
                requestBuilder.header(USER_ID_HEADER, userId);
            }
            if (userRole != null) {
                requestBuilder.header(USER_ROLE_HEADER, userRole);
            }
            if (authorization != null) {
                requestBuilder.header(AUTHORIZATION_HEADER, authorization);
            }
            // Job service returns wrapped response with data field
            JobServiceResponse response = requestBuilder
                    .retrieve()
                    .body(JobServiceResponse.class);
            if (response == null || response.data() == null) {
                throw new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE");
            }
            return response.data();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Job not found");
            }
            if (exception.getStatusCode().is4xxClientError()) {
                HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
                String detail = exception.getResponseBodyAsString();
                String message = "Job request rejected by job-service";
                if (StringUtils.hasText(detail)) {
                    try {
                        com.fasterxml.jackson.databind.JsonNode root =
                                new com.fasterxml.jackson.databind.ObjectMapper().readTree(detail);
                        if (root.hasNonNull("message") && StringUtils.hasText(root.get("message").asText())) {
                            message = root.get("message").asText();
                        }
                    } catch (Exception ignored) {
                    }
                }
                throw new ApiException(status != null ? status : HttpStatus.BAD_REQUEST, message);
            }
            throw exception;
        }
    }

    // Wrapper for job service API response
    private record JobServiceResponse(
            boolean success,
            int statusCode,
            String message,
            JobDetails data,
            String timestamp) {}

    private record JobApiEnvelope(
            Boolean success,
            JobDetails data,
            String status,
            Instant expiresAt,
            UUID companyId,
            List<String> hrEmails,
            String companyName,
            String visibility) {
        JobDetails unwrap() {
            if (data != null) {
                return data;
            }
            if (status != null || expiresAt != null || companyId != null || hrEmails != null || companyName != null || visibility != null) {
                return new JobDetails(status, expiresAt, companyId, hrEmails, companyName, null, null, visibility);
            }
            return null;
        }
    }

    public static final String PRIVATE_JD_OTHER_HR_MESSAGE =
            "JD nội bộ này thuộc quyền quản lý của tài khoản HR khác trong doanh nghiệp";

    public static boolean isPrivateJobAccessibleToHr(JobDetails job, UserPrincipal actor) {
        if (job == null || actor == null || !"HR".equals(actor.role())) {
            return true;
        }
        if (!"PRIVATE".equalsIgnoreCase(job.visibility()) || job.ownerHrId() == null) {
            return true;
        }
        return actor.id() != null && job.ownerHrId().equals(actor.id());
    }

    public static void verifyHrCanAccessJob(JobDetails job, UserPrincipal actor) {
        if (!isPrivateJobAccessibleToHr(job, actor)) {
            throw new ApiException(HttpStatus.FORBIDDEN, PRIVATE_JD_OTHER_HR_MESSAGE);
        }
    }

    public static void ensureJobNotClosed(JobDetails job) {
        if (job != null && "CLOSED".equalsIgnoreCase(job.status())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Tin tuyển dụng đã đóng, chỉ được phép xem thông tin và tải tệp",
                    "JOB_CLOSED");
        }
    }

    public static Set<UUID> findClosedJobIds(JobServiceClient client, java.util.Collection<UUID> jobIds) {
        if (client == null || jobIds == null || jobIds.isEmpty()) {
            return Set.of();
        }
        java.util.Map<UUID, String> statuses = client.getJobStatusesBatch(jobIds);
        if (statuses == null || statuses.isEmpty()) {
            return Set.of();
        }
        Set<UUID> closedIds = new HashSet<>();
        for (java.util.Map.Entry<UUID, String> entry : statuses.entrySet()) {
            if (entry.getKey() != null && "CLOSED".equalsIgnoreCase(entry.getValue())) {
                closedIds.add(entry.getKey());
            }
        }
        return closedIds;
    }

    public java.util.Map<UUID, String> getJobStatusesBatch(java.util.Collection<UUID> jobIds) {
        if (jobIds == null || jobIds.isEmpty() || !StringUtils.hasText(internalServiceToken)) {
            return java.util.Collections.emptyMap();
        }
        List<UUID> distinctIds = jobIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        try {
            JobStatusesResponse response = restClient.post()
                    .uri("/api/v1/jobs/internal/statuses")
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .body(distinctIds)
                    .retrieve()
                    .body(JobStatusesResponse.class);
            return response != null && response.data() != null
                    ? response.data()
                    : java.util.Collections.emptyMap();
        } catch (Exception ignored) {
            return java.util.Collections.emptyMap();
        }
    }

    private record JobStatusesResponse(
            boolean success,
            int statusCode,
            String message,
            java.util.Map<UUID, String> data,
            String timestamp) {}

    public Set<UUID> findRestrictedPrivateJobIdsForHr(UUID companyId, UUID hrUserId) {
        if (companyId == null || hrUserId == null || !StringUtils.hasText(internalServiceToken)) {
            return Set.of();
        }
        try {
            PrivateJobOwnersResponse response = restClient.get()
                    .uri("/api/v1/jobs/internal/companies/{companyId}/private-owners", companyId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(PrivateJobOwnersResponse.class);
            if (response == null || response.data() == null || response.data().isEmpty()) {
                return Set.of();
            }
            Set<UUID> restricted = new HashSet<>();
            for (PrivateJobOwner owner : response.data()) {
                if (owner != null && owner.jobId() != null && owner.ownerHrId() != null
                        && !owner.ownerHrId().equals(hrUserId)) {
                    restricted.add(owner.jobId());
                }
            }
            return restricted;
        } catch (Exception ignored) {
            return Set.of();
        }
    }

    public record PrivateJobOwner(UUID jobId, UUID ownerHrId) {}

    private record PrivateJobOwnersResponse(
            boolean success,
            int statusCode,
            String message,
            List<PrivateJobOwner> data,
            String timestamp) {}

    public record JobDetails(
            String status,
            Instant expiresAt,
            UUID companyId,
            List<String> hrEmails,
            String companyName,
            String title,
            String type,
            String visibility,
            UUID ownerHrId) {
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails, String companyName, String title, String type, String visibility) {
            this(status, expiresAt, companyId, hrEmails, companyName, title, type, visibility, null);
        }
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails, String companyName, String title, String type) {
            this(status, expiresAt, companyId, hrEmails, companyName, title, type, null, null);
        }
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails, String companyName, String title) {
            this(status, expiresAt, companyId, hrEmails, companyName, title, null, null, null);
        }
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails, String companyName) {
            this(status, expiresAt, companyId, hrEmails, companyName, null, null, null, null);
        }
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails) {
            this(status, expiresAt, companyId, hrEmails, null, null, null, null, null);
        }
    }
}
