package com.example.evidenceservice.service;

import com.example.evidenceservice.common.ApiResponse;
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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
public class AssessmentServiceClient {

    private final RestClient assessmentRestClient;
    private final String internalServiceToken;

    public AssessmentServiceClient(
            @Value("${app.assessment.base-url:${ASSESSMENT_SERVICE_URL:http://localhost:8084}}") String assessmentBaseUrl,
            @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}") String internalServiceToken
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.assessmentRestClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(assessmentBaseUrl)
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public void updateSkillEvidence(
            UUID evidenceId,
            UUID adminId,
            String reason,
            Short score,
            String title,
            Boolean verified
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reason", reason != null && !reason.isBlank() ? reason : "Cập nhật từ xử lý báo sai bằng chứng");
        if (score != null) body.put("score", score);
        if (title != null && !title.isBlank()) body.put("title", title.trim());
        if (verified != null) body.put("verified", verified);

        try {
            var spec = assessmentRestClient.put()
                    .uri("/api/v1/admin/evidences/{evidenceId}", evidenceId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id", adminId.toString())
                    .header("X-User-Role", "ADMIN");
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.BadRequest ex) {
            String responseBody = ex.getResponseBodyAsString();
            if (responseBody != null && responseBody.contains("Không có thay đổi nào")) {
                log.info("Bằng chứng evidenceId={} đã có giá trị khớp với yêu cầu cập nhật, bỏ qua bước ghi đè", evidenceId);
                return;
            }
            log.warn("Không thể cập nhật bằng chứng trên assessment-service (evidenceId={}): {}", evidenceId, ex.getMessage());
            throw new IllegalStateException("Không thể đồng bộ cập nhật bằng chứng sang assessment-service: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.warn("Không thể cập nhật bằng chứng trên assessment-service (evidenceId={}): {}", evidenceId, ex.getMessage());
            throw new IllegalStateException("Không thể đồng bộ cập nhật bằng chứng sang assessment-service: " + ex.getMessage(), ex);
        }
    }

    public void updateSkillEvidenceByMentor(
            UUID evidenceId,
            UUID mentorId,
            String reason,
            Short score,
            String title,
            Boolean verified
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("mentorId", mentorId);
        body.put("reason", reason != null && !reason.isBlank() ? reason : "Mentor cập nhật từ xử lý báo sai bằng chứng");
        if (score != null) body.put("score", score);
        if (title != null && !title.isBlank()) body.put("title", title.trim());
        if (verified != null) body.put("verified", verified);

        try {
            var spec = assessmentRestClient.put()
                    .uri("/api/v1/profiles/internal/evidences/{evidenceId}/mentor-resolve", evidenceId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Forbidden ex) {
            throw new SecurityException("Mentor không có quyền cập nhật bằng chứng này");
        } catch (Exception ex) {
            log.warn("Không thể đồng bộ cập nhật bằng chứng bởi Mentor trên assessment-service (evidenceId={}): {}", evidenceId, ex.getMessage());
            throw new IllegalStateException("Không thể đồng bộ cập nhật bằng chứng sang assessment-service: " + ex.getMessage(), ex);
        }
    }

    public record EvidenceMentorInfo(UUID evidenceId, String source, UUID mentorId) {}

    public record EvidenceOwnershipInfo(UUID evidenceId, UUID userId, String source, UUID mentorId) {}

    public Optional<EvidenceOwnershipInfo> getEvidenceInfo(UUID evidenceId) {
        if (evidenceId == null) {
            return Optional.empty();
        }
        try {
            var spec = assessmentRestClient.get()
                    .uri("/api/v1/profiles/internal/evidences/{evidenceId}", evidenceId)
                    .accept(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            ApiResponse<EvidenceOwnershipInfo> res = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Không thể xác thực thông tin sở hữu bằng chứng {} từ assessment-service: {}", evidenceId, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể xác thực bằng chứng từ assessment-service, vui lòng thử lại sau"
            );
        }
    }

    public Optional<EvidenceMentorInfo> getEvidenceMentor(UUID evidenceId, UUID adminId) {
        if (evidenceId == null || adminId == null) {
            return Optional.empty();
        }
        try {
            var spec = assessmentRestClient.get()
                    .uri("/api/v1/admin/evidences/{evidenceId}/mentor", evidenceId)
                    .accept(MediaType.APPLICATION_JSON)
                    .header("X-User-Id", adminId.toString())
                    .header("X-User-Role", "ADMIN");
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            ApiResponse<EvidenceMentorInfo> res = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (Exception ex) {
            log.warn("Không thể lấy thông tin Mentor của bằng chứng {} từ assessment-service: {}", evidenceId, ex.getMessage());
            return Optional.empty();
        }
    }
}
