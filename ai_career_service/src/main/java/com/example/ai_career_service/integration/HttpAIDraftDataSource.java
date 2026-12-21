package com.example.ai_career_service.integration;

import com.example.ai_career_service.integration.AIDraftDataSource;

import com.example.ai_career_service.enums.AIDraftSection;
import com.example.ai_career_service.utils.RequestAuthHeaderResolver;
import com.example.common.logging.TracingClientHttpRequestInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@Primary
public class HttpAIDraftDataSource implements AIDraftDataSource {

    private final RestClient profileClient;
    private final RestClient jobClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    public HttpAIDraftDataSource(
            @Value("${app.integrations.profile-service-url:http://localhost:8082}") String profileServiceUrl,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken,
            ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(8));
        this.profileClient = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .baseUrl(profileServiceUrl)
                .build();
        this.jobClient = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .baseUrl(jobServiceUrl)
                .build();
        this.objectMapper = objectMapper;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Override
    public JsonNode loadInputSnapshot(
            UUID userId,
            UUID cvId,
            AIDraftSection section,
            UUID projectId,
            UUID jobId) {
        ObjectNode snapshot = fetchProfileSnapshot(userId, cvId, projectId);
        snapshot.put("requestedSection", section.name());
        if (jobId != null) {
            JobSkillContext jobContext = fetchJobSkillContext(jobId);
            if (jobContext.title() != null && !jobContext.title().isBlank()) {
                snapshot.put("targetJobTitle", jobContext.title());
            }
            snapshot.set("jobSkills", jobContext.jobSkills());
            snapshot.set("matchedSkills", computeMatchedSkills(snapshot.get("verifiedSkills"), jobContext.jobSkills()));
        }
        return snapshot;
    }

    private ObjectNode fetchProfileSnapshot(UUID userId, UUID cvId, UUID projectId) {
        try {
            RestClient.RequestHeadersSpec<?> request = profileClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder
                                .path("/api/v1/profiles/internal/cvs/{cvId}/snapshot")
                                .queryParam("userId", userId.toString());
                        if (projectId != null) {
                            builder.queryParam("projectId", projectId.toString());
                        }
                        return builder.build(cvId.toString());
                    })
                    .header("X-User-Id", userId.toString());
            if (!internalServiceToken.isBlank()) {
                request = request.header("X-Internal-Service-Token", internalServiceToken);
            }

            String rawBody = request.retrieve()
                    .body(String.class);

            JsonNode response = rawBody != null ? objectMapper.readTree(rawBody) : null;
            if (response == null || !response.has("data") || !response.get("data").isObject()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Profile service returned an invalid CV snapshot");
            }
            return (ObjectNode) response.get("data").deepCopy();
        } catch (RestClientResponseException ex) {
            HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
            if (status == HttpStatus.FORBIDDEN || status == HttpStatus.NOT_FOUND || status == HttpStatus.BAD_REQUEST) {
                throw new ResponseStatusException(status, ex.getResponseBodyAsString(), ex);
            }
            log.warn("Profile service snapshot failed for cvId={} userId={}: status={} body={}",
                    cvId, userId, ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể tải dữ liệu hồ sơ từ profile-service",
                    ex);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.warn("Profile service unavailable for cvId={} userId={}: {}", cvId, userId, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Profile service tạm thời không khả dụng",
                    ex);
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể phân tích dữ liệu hồ sơ từ profile-service",
                    ex);
        }
    }

    private JobSkillContext fetchJobSkillContext(UUID jobId) {
        try {
            var spec = jobClient.get()
                    .uri("/api/v1/jobs/{jobId}", jobId.toString());
            String bearer = RequestAuthHeaderResolver.resolveBearerHeader();
            if (bearer != null) {
                spec = spec.header("Authorization", bearer);
            }
            String rawBody = spec
                    .retrieve()
                    .body(String.class);

            JsonNode response = rawBody != null ? objectMapper.readTree(rawBody) : null;
            if (response == null || !response.has("data") || !response.get("data").isObject()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Job service returned an invalid job payload");
            }
            JsonNode data = response.get("data");
            String title = data.hasNonNull("title") ? data.get("title").asText().trim() : null;
            ArrayNode jobSkillsNode = objectMapper.createArrayNode();
            JsonNode rawSkills = data.get("jobSkills");
            if (rawSkills != null && rawSkills.isArray()) {
                for (JsonNode skill : rawSkills) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    if (skill.hasNonNull("skillId")) {
                        item.put("skillId", skill.get("skillId").asText());
                    }
                    if (skill.hasNonNull("skillCode")) {
                        item.put("skillCode", skill.get("skillCode").asText());
                    }
                    if (skill.hasNonNull("skillName")) {
                        item.put("skillName", skill.get("skillName").asText());
                    }
                    if (skill.hasNonNull("required")) {
                        item.put("required", skill.get("required").asBoolean());
                    }
                    jobSkillsNode.add(objectMapper.valueToTree(item));
                }
            }
            return new JobSkillContext(title, jobSkillsNode);
        } catch (RestClientResponseException ex) {
            HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
            if (status == HttpStatus.NOT_FOUND) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tin tuyển dụng mục tiêu", ex);
            }
            log.warn("Job service failed for jobId={}: status={}", jobId, ex.getStatusCode());
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể tải kỹ năng từ tin tuyển dụng mục tiêu",
                    ex);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.warn("Job service unavailable for jobId={}: {}", jobId, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Job service tạm thời không khả dụng",
                    ex);
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Không thể phân tích kỹ năng từ job-service",
                    ex);
        }
    }

    private ArrayNode computeMatchedSkills(JsonNode verifiedSkills, ArrayNode jobSkills) {
        ArrayNode matched = objectMapper.createArrayNode();
        if (verifiedSkills == null || !verifiedSkills.isArray() || jobSkills == null || jobSkills.isEmpty()) {
            return matched;
        }
        Set<String> jobTokens = new HashSet<>();
        for (JsonNode js : jobSkills) {
            if (js.hasNonNull("skillName")) {
                jobTokens.add(js.get("skillName").asText().trim().toLowerCase(Locale.ROOT));
            }
            if (js.hasNonNull("skillId")) {
                jobTokens.add(js.get("skillId").asText().trim().toLowerCase(Locale.ROOT));
            }
            if (js.hasNonNull("skillCode")) {
                String sc = js.get("skillCode").asText().trim().toLowerCase(Locale.ROOT);
                jobTokens.add(sc);
                if ("java".equals(sc)) {
                    jobTokens.add("java_core");
                }
            }
        }
        for (JsonNode vs : verifiedSkills) {
            String name = vs.hasNonNull("name") ? vs.get("name").asText().trim() : "";
            String code = vs.hasNonNull("code") ? vs.get("code").asText().trim() : "";
            if ((!name.isEmpty() && jobTokens.contains(name.toLowerCase(Locale.ROOT)))
                    || (!code.isEmpty() && jobTokens.contains(code.toLowerCase(Locale.ROOT)))) {
                matched.add(vs.deepCopy());
            }
        }
        return matched;
    }

    private record JobSkillContext(String title, ArrayNode jobSkills) {
    }
}
