package com.example.recruitment_service.integration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class ReportProfileClient {

    private static final Logger log = LoggerFactory.getLogger(ReportProfileClient.class);

    private final RestClient restClient;
    private final String profileServiceUrl;
    private final String internalServiceToken;

    @Autowired
    public ReportProfileClient(
            @Value("${app.integrations.profile-service-url:http://localhost:8082}") String profileServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.profileServiceUrl = profileServiceUrl;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(profileServiceUrl)
                .build();
    }

    public CandidateCoursesInfo getCandidateCourses(List<UUID> userIds) {
        try {
            List<UUID> safeIds = userIds == null ? List.of() : userIds;
            CandidateCoursesEnvelope root = executePost(safeIds);
            return parseResponse(root);
        } catch (HttpClientErrorException.MethodNotAllowed ex) {
            // Fallback sang GET nếu profile-service đang ở phiên bản cũ hơn trong lúc rolling deploy
            try {
                return parseResponse(executeGet(userIds));
            } catch (Exception fallbackEx) {
                log.warn("Fallback GET /candidate-courses thất bại: {}", fallbackEx.getMessage());
                return CandidateCoursesInfo.withWarning(
                        "Không thể kết nối profile-service để lấy danh sách khoá học.");
            }
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("profile-service ({}) chưa có endpoint /api/v1/profiles/internal/candidate-courses: {}", profileServiceUrl, ex.getMessage());
            return CandidateCoursesInfo.withWarning(
                    "profile-service (" + profileServiceUrl + ") chưa cập nhật endpoint khoá học (HTTP 404). Bộ lọc khoá học tạm thời không khả dụng.");
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            log.error("Lỗi xác thực nội bộ khi gọi profile-service ({}): {}", ex.getStatusCode(), ex.getMessage());
            return CandidateCoursesInfo.withWarning(
                    "Không thể xác thực nội bộ với profile-service (kiểm tra INTERNAL_SERVICE_TOKEN). Bộ lọc khoá học tạm thời không khả dụng.");
        } catch (HttpClientErrorException ex) {
            log.warn("profile-service trả lỗi {}: {}", ex.getStatusCode(), ex.getMessage());
            return CandidateCoursesInfo.withWarning(
                    "profile-service trả lỗi HTTP " + ex.getStatusCode().value() + " khi lấy danh sách khoá học.");
        } catch (Exception ex) {
            log.warn("Không thể lấy danh sách khoá học ứng viên từ profile-service ({}): {}", profileServiceUrl, ex.getMessage());
            return CandidateCoursesInfo.withWarning(
                    "Không thể kết nối profile-service (" + profileServiceUrl + ") để lấy danh sách khoá học.");
        }
    }

    private CandidateCoursesEnvelope executePost(List<UUID> userIds) {
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/api/v1/profiles/internal/candidate-courses")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("userIds", userIds));
        if (!internalServiceToken.isBlank()) {
            spec = spec.header("X-Internal-Service-Token", internalServiceToken);
        }
        return spec.retrieve().body(CandidateCoursesEnvelope.class);
    }

    private CandidateCoursesEnvelope executeGet(List<UUID> userIds) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/api/v1/profiles/internal/candidate-courses");
        if (userIds != null && !userIds.isEmpty()) {
            for (UUID id : userIds.stream().limit(150).toList()) {
                uri.queryParam("userIds", id);
            }
        }
        RestClient.RequestHeadersSpec<?> spec = restClient.get().uri(uri.toUriString());
        if (!internalServiceToken.isBlank()) {
            spec = spec.header("X-Internal-Service-Token", internalServiceToken);
        }
        return spec.retrieve().body(CandidateCoursesEnvelope.class);
    }

    private CandidateCoursesInfo parseResponse(CandidateCoursesEnvelope root) {
        CandidateCoursesPayload data = root != null ? root.data() : null;
        if (data == null) {
            return CandidateCoursesInfo.empty();
        }

        Map<UUID, String> userCourses = new LinkedHashMap<>();
        if (data.userCourses() != null) {
            for (Map.Entry<String, String> entry : data.userCourses().entrySet()) {
                try {
                    String val = entry.getValue() == null ? "" : entry.getValue().trim();
                    userCourses.put(UUID.fromString(entry.getKey()), val);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        List<String> courses = new ArrayList<>();
        if (data.courses() != null) {
            for (String c : data.courses()) {
                String text = c == null ? "" : c.trim();
                if (!text.isEmpty()) {
                    courses.add(text);
                }
            }
        }
        return new CandidateCoursesInfo(userCourses, courses, null);
    }

    private record CandidateCoursesEnvelope(CandidateCoursesPayload data) {
    }

    private record CandidateCoursesPayload(Map<String, String> userCourses, List<String> courses) {
    }

    public record CandidateCoursesInfo(Map<UUID, String> userCourses, List<String> courses, String warning) {
        public CandidateCoursesInfo(Map<UUID, String> userCourses, List<String> courses) {
            this(userCourses, courses, null);
        }

        public static CandidateCoursesInfo empty() {
            return new CandidateCoursesInfo(Map.of(), List.of(), null);
        }

        public static CandidateCoursesInfo withWarning(String warning) {
            return new CandidateCoursesInfo(Map.of(), List.of(), warning);
        }
    }
}
