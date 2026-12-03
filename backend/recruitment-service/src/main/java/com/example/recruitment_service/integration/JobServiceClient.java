package com.example.recruitment_service.integration;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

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

    private final RestClient restClient;
    private final String jobPath;
    private final UpstreamResilienceSupport resilience;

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

    public JobDetails getJob(UUID jobId, String authorization) {
        return resilience.execute(
                CLIENT_NAME,
                () -> fetchJob(jobId, authorization),
                () -> new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE"));
    }

    private JobDetails fetchJob(UUID jobId, String authorization) {
        JobApiEnvelope envelope;
        try {
            var request = restClient.get().uri(jobPath, jobId);
            if (StringUtils.hasText(authorization)) {
                request = request.header(HttpHeaders.AUTHORIZATION, authorization);
            }
            envelope = request.retrieve().body(JobApiEnvelope.class);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Job not found");
            }
            if (exception.getStatusCode().is4xxClientError()) {
                HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
                throw new ApiException(
                        status != null ? status : HttpStatus.BAD_REQUEST,
                        "Job request rejected by job-service");
            }
            throw exception;
        }
        JobDetails job = envelope != null ? envelope.unwrap() : null;
        if (job == null) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Dịch vụ tin tuyển dụng tạm thời gián đoạn, vui lòng thử lại sau",
                    "SERVICE_UNAVAILABLE");
        }
        return job;
    }

    private record JobApiEnvelope(
            Boolean success,
            JobDetails data,
            String status,
            Instant expiresAt,
            UUID companyId,
            List<String> hrEmails,
            String companyName) {
        JobDetails unwrap() {
            if (data != null) {
                return data;
            }
            if (status != null || expiresAt != null || companyId != null || hrEmails != null || companyName != null) {
                return new JobDetails(status, expiresAt, companyId, hrEmails, companyName);
            }
            return null;
        }
    }

    public record JobDetails(
            String status,
            Instant expiresAt,
            UUID companyId,
            List<String> hrEmails,
            String companyName) {
        public JobDetails(String status, Instant expiresAt, UUID companyId, List<String> hrEmails) {
            this(status, expiresAt, companyId, hrEmails, null);
        }
    }
}
