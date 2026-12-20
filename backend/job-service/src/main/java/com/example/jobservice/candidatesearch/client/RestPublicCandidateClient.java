package com.example.jobservice.candidatesearch.client;

import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "candidate.skills.stub", havingValue = "false", matchIfMissing = true)
public class RestPublicCandidateClient implements PublicCandidateClient {

    private static final Logger log = LoggerFactory.getLogger(RestPublicCandidateClient.class);

    private final RestClient restClient;
    private final ObjectMapper mapper;
    private final String internalServiceToken;

    public RestPublicCandidateClient(String baseUrl, ObjectMapper mapper) {
        this(baseUrl, "", mapper);
    }

    @Autowired
    public RestPublicCandidateClient(
            @Value("${candidate.skills.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String baseUrl,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken,
            @Autowired(required = false) ObjectMapper mapper) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(5));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        this.mapper = mapper != null ? mapper : new ObjectMapper().findAndRegisterModules();
    }

    private String resolveAuthHeader() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            String auth = servletAttrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null && !auth.isBlank()) {
                return auth;
            }
        }
        return null;
    }

    @Override
    public List<PublicCandidate> search(List<String> skillCodes, int page, int size) {
        try {
            String skills = skillCodes == null || skillCodes.isEmpty() ? null : String.join(",", skillCodes);
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(u -> {
                        var b = u.path("/api/v1/profiles/internal/public-candidates");
                        if (skills != null) b = b.queryParam("skillCodes", skills);
                        return b.queryParam("page", page).queryParam("size", size).build();
                    })
                    .accept(MediaType.APPLICATION_JSON);

            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String auth = resolveAuthHeader();
            if (auth != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, auth);
            }
            String body = spec.retrieve().body(String.class);
            return parse(body);
        } catch (Exception e) {
            log.warn("Không thể tìm ứng viên public từ profile-service: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<UUID> listPublicUserIds() {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/profiles/internal/public-user-ids")
                    .accept(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String auth = resolveAuthHeader();
            if (auth != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, auth);
            }
            String body = spec.retrieve().body(String.class);
            if (body == null || body.isBlank()) return List.of();
            JsonNode root = mapper.readTree(body);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data == null || !data.isArray()) return List.of();
            List<UUID> ids = new ArrayList<>(data.size());
            for (JsonNode n : data) {
                if (!n.isNull()) ids.add(UUID.fromString(n.asText()));
            }
            return ids;
        } catch (Exception e) {
            log.warn("Không thể lấy danh sách ID ứng viên public từ profile-service: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public List<PublicCandidate> getByUserIds(List<UUID> userIds) {
        return getByUserIdsWithStatus(userIds).items();
    }

    @Override
    public PublicCandidateBatchResult getByUserIdsWithStatus(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new PublicCandidateBatchResult(List.of(), false);
        }
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/api/v1/profiles/internal/batch-public-candidates")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String auth = resolveAuthHeader();
            if (auth != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, auth);
            }
            org.springframework.http.ResponseEntity<String> entity = spec.body(userIds).retrieve().toEntity(String.class);
            String degradedHeader = entity.getHeaders().getFirst("X-Assessments-Degraded");
            boolean degraded = "true".equalsIgnoreCase(degradedHeader);
            return new PublicCandidateBatchResult(parse(entity.getBody()), degraded);
        } catch (Exception e) {
            log.warn("Không thể lấy thông tin batch ứng viên public từ profile-service: {}", e.getMessage());
            return new PublicCandidateBatchResult(List.of(), true);
        }
    }

    private List<PublicCandidate> parse(String body) {
        if (body == null || body.isBlank()) return List.of();
        try {
            JsonNode root = mapper.readTree(body);
            JsonNode data = root != null && root.has("data") ? root.get("data") : root;
            if (data == null || data.isNull()) return List.of();
            JsonNode arr = data.isObject() && data.has("items")
                    ? data.get("items")
                    : (data.isObject() && data.has("content") ? data.get("content") : (data.isArray() ? data : null));
            if (arr == null || !arr.isArray()) return List.of();
            List<PublicCandidate> out = new ArrayList<>(arr.size());
            for (JsonNode n : arr) {
                UUID uid = n.hasNonNull("userId") ? UUID.fromString(n.get("userId").asText()) : null;
                if (uid == null) continue;
                List<CandidateSkillScore> skills = new ArrayList<>();
                if (n.has("skills") && n.get("skills").isArray()) {
                    for (JsonNode s : n.get("skills")) {
                        skills.add(new CandidateSkillScore(
                                s.hasNonNull("id") ? s.get("id").asText() : null,
                                s.hasNonNull("code") ? s.get("code").asText() : null,
                                s.hasNonNull("name") ? s.get("name").asText() : null,
                                s.has("verifiedScore") && s.get("verifiedScore").isNumber() ? s.get("verifiedScore").asInt() : null,
                                null));
                    }
                }
                out.add(new PublicCandidate(
                        uid,
                        n.path("fullName").asText(null),
                        n.path("avatarUrl").asText(null),
                        n.path("title").asText(null),
                        n.path("program").asText(null),
                        skills));
            }
            return out;
        } catch (Exception e) {
            log.warn("Không parse được danh sách ứng viên public: {}", e.getMessage());
            return List.of();
        }
    }
}
