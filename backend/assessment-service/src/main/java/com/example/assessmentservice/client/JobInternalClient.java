package com.example.assessmentservice.client;

import com.example.assessmentservice.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.*;

@Slf4j
@Component
public class JobInternalClient {

    public record JobSkillItem(
            String skillId,
            String skillCode,
            String skillName,
            boolean required,
            int minScore
    ) {}

    public record MentorEnrolledCandidateRow(
            UUID userId,
            String candidateEmail,
            String candidateName,
            UUID jobId,
            String jobTitle,
            String companyName,
            String iocBatchId,
            String iocBatchName
    ) {}

    public record CandidateJobSummaryRow(
            UUID jobId,
            String title,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            String status,
            UUID assignedMentorId,
            String assignedMentorEmail,
            String assignedMentorName,
            String iocBatchId,
            String iocBatchName,
            int skillCount,
            List<JobSkillItem> skills
    ) {}

    public record JobSkillsDetailRow(
            UUID jobId,
            String title,
            String position,
            UUID companyId,
            String companyName,
            String visibility,
            String status,
            UUID assignedMentorId,
            String assignedMentorEmail,
            String assignedMentorName,
            String iocBatchId,
            String iocBatchName,
            List<UUID> enrolledCandidateIds,
            List<JobSkillItem> skills
    ) {}

    private final RestClient restClient;
    private final String internalServiceToken;

    public JobInternalClient(
            @Value("${app.job.base-url:${JOB_SERVICE_URL:http://localhost:8085}}") String jobServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:local-internal-token}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        this.restClient = RestClient.builder()
                .baseUrl(jobServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public List<MentorEnrolledCandidateRow> getMentorEnrolledCandidates(UUID mentorId, String mentorEmail) {
        if (mentorId == null) return List.of();
        try {
            ApiResponse<List<MentorEnrolledCandidateRow>> res = withToken(
                    restClient.get().uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates");
                        if (StringUtils.hasText(mentorEmail)) {
                            b.queryParam("mentorEmail", mentorEmail.trim());
                        }
                        return b.build(mentorId);
                    })
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Không lấy được ứng viên Private JD của mentor {} từ job-service: {}", mentorId, ex.getMessage());
            return List.of();
        }
    }

    public List<CandidateJobSummaryRow> getCandidateJds(UUID candidateUserId, Collection<UUID> extraJobIds) {
        if (candidateUserId == null) return List.of();
        try {
            ApiResponse<List<CandidateJobSummaryRow>> res = withToken(
                    restClient.get().uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/jobs/internal/candidates/{userId}/jds");
                        if (extraJobIds != null && !extraJobIds.isEmpty()) {
                            for (UUID jid : extraJobIds) {
                                if (jid != null) b.queryParam("extraJobIds", jid.toString());
                            }
                        }
                        return b.build(candidateUserId);
                    })
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Không lấy được danh sách JD của ứng viên {} từ job-service: {}", candidateUserId, ex.getMessage());
            return List.of();
        }
    }

    public Optional<JobSkillsDetailRow> getJobSkillsDetail(UUID jobId) {
        if (jobId == null) return Optional.empty();
        try {
            ApiResponse<JobSkillsDetailRow> res = withToken(
                    restClient.get().uri("/api/v1/jobs/internal/{jobId}/skills-detail", jobId)
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (Exception ex) {
            log.warn("Không lấy được chi tiết kỹ năng JD {} từ job-service: {}", jobId, ex.getMessage());
            return Optional.empty();
        }
    }

    private RestClient.RequestHeadersSpec<?> withToken(RestClient.RequestHeadersSpec<?> spec) {
        RestClient.RequestHeadersSpec<?> s = spec.accept(MediaType.APPLICATION_JSON);
        if (StringUtils.hasText(internalServiceToken)) {
            s = s.header("X-Internal-Service-Token", internalServiceToken);
        }
        return s;
    }
}
