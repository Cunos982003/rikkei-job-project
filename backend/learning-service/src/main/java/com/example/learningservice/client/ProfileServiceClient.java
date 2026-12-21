package com.example.learningservice.client;

import com.example.learningservice.model.dto.response.ProfileSkillResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.learningservice.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class ProfileServiceClient {

    private final RestClient restClient;
    private RestClient profileDirectRestClient;
    private final String profileServiceUrl;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    @Autowired
    public ProfileServiceClient(
            RestClient.Builder restClientBuilder,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${app.integrations.assessment-service-url:${ASSESSMENT_SERVICE_URL:http://localhost:8084}}") String profileServiceUrl,
            @Value("${app.integrations.profile-service-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String directProfileServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.profileServiceUrl = profileServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = restClientBuilder
                .baseUrl(profileServiceUrl)
                .requestFactory(requestFactory)
                .build();
        String normalizedDirectUrl = (directProfileServiceUrl != null && !directProfileServiceUrl.isBlank())
                ? directProfileServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8082";
        this.profileDirectRestClient = RestClient.builder()
                .baseUrl(normalizedDirectUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    ProfileServiceClient(RestClient restClient, String profileServiceUrl, ObjectMapper objectMapper) {
        this(restClient, profileServiceUrl, objectMapper, "");
    }

    ProfileServiceClient(RestClient restClient, String profileServiceUrl, ObjectMapper objectMapper, String internalServiceToken) {
        this.restClient = restClient;
        this.profileServiceUrl = profileServiceUrl;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public List<ProfileSkillResponse> getCandidateSkills(UUID userId, String authorizationHeader) {
        log.debug("Gọi dịch vụ đánh giá tại {}/api/v1/profiles/internal/{}/skills cho userId: {}",
                profileServiceUrl, userId, userId);
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/profiles/internal/{userId}/skills", userId);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            } else if (authorizationHeader != null && !authorizationHeader.isBlank()) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authorizationHeader);
            }
            String rawJson = spec
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, resp) -> {
                        log.warn("Dịch vụ hồ sơ trả về trạng thái lỗi {} cho userId: {}", resp.getStatusCode(), userId);
                        throw new BusinessException(
                                "Dịch vụ hồ sơ năng lực đang tạm thời gián đoạn (" + resp.getStatusCode().value() + "). Vui lòng thử lại sau.",
                                HttpStatus.SERVICE_UNAVAILABLE
                        );
                    })
                    .body(String.class);

            if (rawJson == null || rawJson.isBlank()) {
                log.warn("Dịch vụ hồ sơ trả về phản hồi rỗng cho userId: {}", userId);
                throw new BusinessException(
                        "Dữ liệu kỹ năng từ dịch vụ hồ sơ không hợp lệ. Vui lòng thử lại sau.",
                        HttpStatus.SERVICE_UNAVAILABLE
                );
            }

            JsonNode root = objectMapper.readTree(rawJson);
            // Bóc tách linh hoạt: nếu bọc trong ApiResponse thì lấy trường "data", nếu là mảng thô thì lấy root
            JsonNode dataNode = (root.has("data") && !root.get("data").isNull()) ? root.get("data") : root;

            if (dataNode != null && dataNode.isArray()) {
                List<ProfileSkillResponse> skills = objectMapper.convertValue(
                        dataNode,
                        new TypeReference<List<ProfileSkillResponse>>() {}
                );
                log.info("Lấy thành công {} kỹ năng từ dịch vụ hồ sơ cho userId: {}", skills != null ? skills.size() : 0, userId);
                return skills != null ? skills : Collections.emptyList();
            }

            log.warn("Dữ liệu kỹ năng từ dịch vụ hồ sơ không phải là mảng hợp lệ cho userId: {}", userId);
            throw new BusinessException(
                    "Định dạng dữ liệu kỹ năng từ dịch vụ hồ sơ không hợp lệ.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Không thể kết nối hoặc phân tích dữ liệu từ dịch vụ hồ sơ tại {} cho userId {}: {}", profileServiceUrl, userId, e.getMessage());
            throw new BusinessException(
                    "Không thể kết nối đến dịch vụ hồ sơ năng lực. Vui lòng thử lại sau.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    public boolean isMentorAssignedToCandidate(UUID mentorId, String mentorEmail, UUID candidateUserId) {
        if (mentorId == null || candidateUserId == null || internalServiceToken.isBlank() || profileDirectRestClient == null) {
            return false;
        }
        try {
            String raw = profileDirectRestClient.get()
                    .uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/profiles/internal/mentor/assigned-candidates")
                                .queryParam("mentorId", mentorId);
                        if (mentorEmail != null && !mentorEmail.isBlank()) {
                            b.queryParam("mentorEmail", mentorEmail.trim());
                        }
                        return b.build();
                    })
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return false;
            }
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") && !root.get("data").isNull() ? root.get("data") : root;
            if (data != null && data.isArray()) {
                String expectedId = candidateUserId.toString();
                for (JsonNode row : data) {
                    if (row.hasNonNull("userId") && expectedId.equalsIgnoreCase(row.get("userId").asText())) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception ex) {
            log.warn("Không thể kiểm tra phân công IOC mentorId={} với candidateUserId={} từ profile-service: {}",
                    mentorId, candidateUserId, ex.getMessage());
            return false;
        }
    }

    public boolean syncLmsSkillEvidence(UUID userId, String skillCode, String courseId, String courseName, Short score) {
        log.info("Đồng bộ bằng chứng LMS sang profile-service: userId={}, skillCode={}, courseId={}, score={}",
                userId, skillCode, courseId, score);
        try {
            RestClient.RequestBodySpec reqSpec = restClient.post()
                    .uri("/api/v1/profiles/internal/lms-evidence")
                    .header("X-User-Id", userId.toString());
            if (!internalServiceToken.isBlank()) {
                reqSpec = reqSpec.header("X-Internal-Service-Token", internalServiceToken);
            }
            reqSpec.body(java.util.Map.of(
                            "userId", userId.toString(),
                            "skillCode", skillCode,
                            "courseId", courseId,
                            "courseName", courseName != null ? courseName : courseId,
                            "score", score
                    ))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Đồng bộ bằng chứng LMS sang profile-service thành công");
            return true;
        } catch (Exception e) {
            log.warn("Không thể đồng bộ bằng chứng LMS sang profile-service tại {}: {}", profileServiceUrl, e.getMessage());
            return false;
        }
    }
}
