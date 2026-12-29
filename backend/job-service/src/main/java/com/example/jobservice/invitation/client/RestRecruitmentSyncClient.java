package com.example.jobservice.invitation.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.*;

@Component
public class RestRecruitmentSyncClient implements RecruitmentSyncClient {
    private static final Logger log = LoggerFactory.getLogger(RestRecruitmentSyncClient.class);
    private final RestClient rest;
    private final ObjectMapper mapper;
    private final String internalServiceToken;

    public RestRecruitmentSyncClient(String baseUrl, ObjectMapper mapper) {
        this(baseUrl, mapper, "");
    }

    @Autowired
    public RestRecruitmentSyncClient(
            @Value("${recruitment.base-url:${RECRUITMENT_SERVICE_URL:http://localhost:8086}}") String baseUrl,
            ObjectMapper mapper,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(baseUrl)
                .build();
        this.mapper = mapper;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Override
    public Set<UUID> appliedJobIds(String authorization) {
        Set<UUID> ids = new HashSet<>();
        try {
            RestClient.RequestHeadersSpec<?> spec = rest.get().uri("/api/v1/me/recruitments");
            if (authorization != null && !authorization.isBlank()) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authorization);
            }
            String body = spec.retrieve().body(String.class);
            JsonNode root = mapper.readTree(body);
            JsonNode data = root != null && root.has("data") ? root.get("data") : root;
            if (data != null && data.isArray()) {
                for (JsonNode n : data) {
                    String status = n.hasNonNull("status") ? n.get("status").asText() : "";
                    if ("WITHDRAWN".equalsIgnoreCase(status)) {
                        continue;
                    }
                    if (n.hasNonNull("jobId")) {
                        ids.add(UUID.fromString(n.get("jobId").asText()));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Không đồng bộ được recruitment: {}", e.getMessage());
        }
        return ids;
    }

    @Override
    public Map<UUID, String> getApplicationStatusesByJob(UUID jobId, Collection<UUID> userIds) {
        if (jobId == null || userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UUID> distinctIds = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .limit(500)
                .toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            RestClient.RequestBodySpec spec = rest.post()
                    .uri("/api/v1/recruitment/applications/statuses-by-job")
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String body = spec
                    .body(Map.of("jobId", jobId, "userIds", distinctIds))
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return Collections.emptyMap();
            }
            JsonNode root = mapper.readTree(body);
            JsonNode data = root != null && root.has("data") ? root.get("data") : root;
            if (data == null || !data.isObject()) {
                return Collections.emptyMap();
            }
            Map<UUID, String> result = new HashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = data.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (entry.getValue() != null && entry.getValue().isTextual()) {
                    try {
                        result.put(UUID.fromString(entry.getKey()), entry.getValue().asText());
                    } catch (IllegalArgumentException ignored) {
                        // skip malformed UUID key
                    }
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Không lấy được trạng thái ứng tuyển theo jobId={}: {}", jobId, e.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public void notifyJobClosed(UUID jobId, String jobTitle, String reason) {
        if (jobId == null) {
            return;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (jobTitle != null && !jobTitle.isBlank()) {
                payload.put("jobTitle", jobTitle.trim());
            }
            if (reason != null && !reason.isBlank()) {
                payload.put("reason", reason.trim());
            }
            RestClient.RequestBodySpec spec = rest.post()
                    .uri("/api/v1/recruitments/internal/jobs/{jobId}/notify-closed", jobId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(payload).retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.warn("Không gửi được thông báo đóng JD sang recruitment-service (jobId={}): {}", jobId, e.getMessage());
        }
    }
}

