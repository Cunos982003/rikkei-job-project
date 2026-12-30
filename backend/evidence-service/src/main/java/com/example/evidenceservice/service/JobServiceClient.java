package com.example.evidenceservice.service;

import com.example.evidenceservice.common.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Component
public class JobServiceClient {

    public record EnrollmentContextDto(
            UUID jobId,
            String jobTitle,
            UUID companyId,
            String companyName,
            String iocBatchId,
            String iocBatchName,
            UUID mentorId,
            String mentorName,
            String mentorEmail,
            UUID candidateUserId,
            String candidateName,
            String candidateEmail,
            boolean activeEnrolled,
            UUID ownerHrId
    ) {
        public EnrollmentContextDto(
                UUID jobId,
                String jobTitle,
                UUID companyId,
                String companyName,
                String iocBatchId,
                String iocBatchName,
                UUID mentorId,
                String mentorName,
                String mentorEmail,
                UUID candidateUserId,
                String candidateName,
                String candidateEmail,
                boolean activeEnrolled
        ) {
            this(jobId, jobTitle, companyId, companyName, iocBatchId, iocBatchName, mentorId,
                    mentorName, mentorEmail, candidateUserId, candidateName, candidateEmail, activeEnrolled, null);
        }
    }

    public record ExecuteComplaintActionPayload(
            UUID complaintId,
            String actionType,
            String violationType,
            UUID violatingUserId,
            UUID replacementUserId,
            UUID actorId,
            String reason
    ) {}

    public record ExecuteComplaintActionData(
            UUID complaintId,
            String syncStatus,
            List<String> warnings,
            boolean idempotentReplay,
            String appliedRestrictionType,
            String replacementCandidateName,
            String replacementCandidateEmail
    ) {}

    public record ExecutionOutcome(
            boolean synced,
            boolean businessConflict,
            boolean retryableFailure,
            String errorMessage,
            String appliedRestrictionType,
            String replacementCandidateName,
            String replacementCandidateEmail
    ) {
        public static ExecutionOutcome ok(ExecuteComplaintActionData data) {
            return new ExecutionOutcome(
                    true, false, false, null,
                    data != null ? data.appliedRestrictionType() : null,
                    data != null ? data.replacementCandidateName() : null,
                    data != null ? data.replacementCandidateEmail() : null
            );
        }

        public static ExecutionOutcome conflict(String message) {
            return new ExecutionOutcome(false, true, false, message, null, null, null);
        }

        public static ExecutionOutcome retryable(String message) {
            return new ExecutionOutcome(false, false, true, message, null, null, null);
        }
    }

    private final RestClient restClient;
    private final String serviceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JobServiceClient(
            @Value("${app.job.base-url:${JOB_SERVICE_URL:http://localhost:8085}}") String jobBaseUrl,
            @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}") String serviceToken
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(20000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(jobBaseUrl)
                .build();
        this.serviceToken = serviceToken != null ? serviceToken.trim() : "";
    }

    public boolean closeViolatingJob(UUID jobId, String reason) {
        try {
            var spec = restClient.post()
                    .uri("/api/v1/jobs/internal/{id}/close", jobId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!serviceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", serviceToken);
            }
            spec.body(Map.of("reason", reason != null ? reason : "Đóng do vi phạm"))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Không thể tự động đóng tin tuyển dụng jobId={}: {}", jobId, ex.getMessage());
            return false;
        }
    }

    public boolean lockViolatingCompany(UUID companyId, String reason, UUID actorId) {
        if (companyId == null) return false;
        try {
            Map<String, String> body = new LinkedHashMap<>();
            body.put("reason", reason != null && !reason.isBlank() ? reason.trim() : "Khóa doanh nghiệp do vi phạm");
            if (actorId != null) {
                body.put("actorId", actorId.toString());
            }
            var spec = restClient.post()
                    .uri("/api/v1/jobs/internal/companies/{id}/lock", companyId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!serviceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", serviceToken);
            }
            spec.body(body)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Không thể tự động khóa doanh nghiệp vi phạm companyId={}: {}", companyId, ex.getMessage());
            return false;
        }
    }

    public EnrollmentContextDto getEnrollmentContext(UUID jobId, UUID candidateId) {
        try {
            var spec = restClient.get()
                    .uri("/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}", jobId, candidateId)
                    .accept(MediaType.APPLICATION_JSON);
            if (!serviceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", serviceToken);
            }
            ApiResponse<EnrollmentContextDto> res = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (res == null || res.data() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không nhận được ngữ cảnh thực tập từ job-service");
            }
            return res.data();
        } catch (HttpClientErrorException ex) {
            String msg = extractErrorMessage(ex.getResponseBodyAsString(), ex.getMessage());
            HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
            throw new ResponseStatusException(status != null ? status : HttpStatus.CONFLICT, msg);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Lỗi kết nối job-service khi lấy enrollment context (jobId={}, candidateId={}): {}", jobId, candidateId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể kết nối job-service để xác thực học viên: " + ex.getMessage());
        }
    }

    public ExecutionOutcome executeComplaintAction(UUID jobId, ExecuteComplaintActionPayload payload) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("complaintId", payload.complaintId());
            body.put("actionType", payload.actionType());
            body.put("violationType", payload.violationType());
            body.put("violatingUserId", payload.violatingUserId());
            if (payload.replacementUserId() != null) {
                body.put("replacementUserId", payload.replacementUserId());
            }
            body.put("actorId", payload.actorId());
            body.put("reason", payload.reason());

            var spec = restClient.post()
                    .uri("/api/v1/jobs/internal/{jobId}/execute-complaint-action", jobId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);
            if (!serviceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", serviceToken);
            }
            ApiResponse<ExecuteComplaintActionData> res = spec.body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            ExecuteComplaintActionData data = res != null ? res.data() : null;
            if (data == null) {
                return ExecutionOutcome.retryable("job-service không trả về kết quả thực thi");
            }
            if ("SYNCED".equalsIgnoreCase(data.syncStatus())) {
                return ExecutionOutcome.ok(data);
            }
            String warn = (data.warnings() != null && !data.warnings().isEmpty())
                    ? String.join(" | ", data.warnings())
                    : "Đồng bộ downstream sang recruitment/profile chưa hoàn tất";
            return ExecutionOutcome.retryable(warn);
        } catch (HttpClientErrorException ex) {
            String msg = extractErrorMessage(ex.getResponseBodyAsString(), ex.getMessage());
            // 401/403 token error is an infra issue (retryable); 400/404/409 are business conflicts
            int code = ex.getStatusCode().value();
            if (code == 401 || code == 403) {
                return ExecutionOutcome.retryable("Lỗi xác thực nội bộ với job-service (" + code + "): " + msg);
            }
            return ExecutionOutcome.conflict(msg);
        } catch (Exception ex) {
            log.warn("Lỗi kết nối job-service khi thực thi khiếu nại (jobId={}, complaintId={}): {}",
                    jobId, payload.complaintId(), ex.getMessage());
            return ExecutionOutcome.retryable("Lỗi kết nối job-service: " + ex.getMessage());
        }
    }

    public boolean compensateComplaintAction(UUID complaintId, UUID actorId, String reason) {
        if (complaintId == null) {
            return true;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            if (actorId != null) {
                body.put("actorId", actorId);
            }
            body.put("reason", reason != null ? reason : "Hoàn tác khiếu nại từ trạng thái lỗi thực thi");
            var spec = restClient.post()
                    .uri("/api/v1/jobs/internal/complaints/{complaintId}/compensate", complaintId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!serviceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", serviceToken);
            }
            spec.body(body).retrieve().toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Lỗi hoàn tác khiếu nại sang job-service (complaintId={}): {}", complaintId, ex.getMessage());
            return false;
        }
    }

    public record PrivateJobOwner(UUID jobId, UUID ownerHrId) {}

    public Set<UUID> findRestrictedPrivateJobIdsForHr(UUID companyId, UUID hrUserId) {
        if (companyId == null || hrUserId == null) {
            return Set.of();
        }
        if (serviceToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Thiếu cấu hình X-Internal-Service-Token để xác minh quyền truy cập JD nội bộ");
        }
        try {
            var spec = restClient.get()
                    .uri("/api/v1/jobs/internal/companies/{id}/private-owners", companyId)
                    .header("X-Internal-Service-Token", serviceToken);
            ApiResponse<List<PrivateJobOwner>> response = spec.retrieve()
                    .body(new ParameterizedTypeReference<ApiResponse<List<PrivateJobOwner>>>() {});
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
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Không thể tải danh sách chủ sở hữu JD nội bộ cho companyId={}: {}", companyId, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể xác minh quyền truy cập JD nội bộ từ job-service",
                    ex);
        }
    }

    private String extractErrorMessage(String body, String fallback) {
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node.hasNonNull("message") && !node.get("message").asText().isBlank()) {
                    return node.get("message").asText();
                }
            } catch (Exception ignored) {
            }
        }
        return fallback != null ? fallback : "Yêu cầu bị từ chối bởi job-service";
    }
}
