package com.example.jobservice.internalproposal.client;

import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.IocBatchOptionDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.*;

@Component
public class InternalIocSyncClient {

    private static final Logger log = LoggerFactory.getLogger(InternalIocSyncClient.class);

    public record EnrolledCandidatePayload(
            UUID userId,
            String candidateEmail,
            String candidateName
    ) {}

    public record PrivateJobIocSyncCommand(
            UUID jobId,
            UUID companyId,
            String companyName,
            String jobTitle,
            String position,
            String iocBatchId,
            String iocBatchName,
            String groupName,
            String topicName,
            UUID mentorId,
            String mentorEmail,
            LocalDate startDate,
            LocalDate endDate,
            UUID actorId,
            List<EnrolledCandidatePayload> candidates
    ) {}

    public record SyncOutcome(
            String status,
            List<String> warnings
    ) {}

    public record ActiveInternshipMatch(
            UUID userId,
            UUID jobId,
            String jobTitle,
            String batchId,
            String source
    ) {}

    private final RestClient recruitmentClient;
    private final RestClient profileClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    @Autowired
    public InternalIocSyncClient(
            @Value("${recruitment.base-url:${RECRUITMENT_SERVICE_URL:http://localhost:8086}}") String recruitmentUrl,
            @Value("${candidate.skills.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String profileUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:${internal.service.token:}}}") String internalServiceToken,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.recruitmentClient = buildClient(recruitmentUrl);
        this.profileClient = buildClient(profileUrl);
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    private static RestClient buildClient(String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String resolved = StringUtils.hasText(baseUrl) ? baseUrl.trim().replaceAll("/+$", "") : "http://localhost:8080";
        return RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public SyncOutcome syncPrivateJobEnrollment(PrivateJobIocSyncCommand command) {
        if (command == null || command.candidates() == null || command.candidates().isEmpty()) {
            return new SyncOutcome("SYNCED", List.of());
        }
        List<String> warnings = new ArrayList<>();

        Map<String, Object> recBody = new LinkedHashMap<>();
        recBody.put("jobId", command.jobId());
        recBody.put("companyId", command.companyId());
        recBody.put("batchId", command.iocBatchId());
        recBody.put("mentorId", command.mentorId());
        recBody.put("mentorEmail", command.mentorEmail());
        recBody.put("actorId", command.actorId());
        recBody.put("candidates", command.candidates().stream().map(c -> Map.of(
                "userId", c.userId(),
                "email", c.candidateEmail() != null ? c.candidateEmail() : "",
                "fullName", c.candidateName() != null ? c.candidateName() : ""
        )).toList());

        String recResponseBody = postForBodyWithRetry(recruitmentClient, "/api/v1/recruitments/internal/ioc-enroll", recBody,
                "recruitment-service", warnings);
        boolean recOk = recResponseBody != null;

        List<EnrolledCandidatePayload> acceptedForProfile = command.candidates();
        if (recOk && StringUtils.hasText(recResponseBody)) {
            try {
                JsonNode root = objectMapper.readTree(recResponseBody);
                JsonNode data = root.has("data") ? root.get("data") : root;
                if (data != null && data.has("acceptedUserIds") && data.get("acceptedUserIds").isArray()) {
                    Set<UUID> acceptedSet = new HashSet<>();
                    for (JsonNode idNode : data.get("acceptedUserIds")) {
                        if (idNode != null && idNode.isTextual()) {
                            try {
                                acceptedSet.add(UUID.fromString(idNode.asText().trim()));
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                    acceptedForProfile = command.candidates().stream()
                            .filter(c -> c.userId() != null && acceptedSet.contains(c.userId()))
                            .toList();
                }
                if (data != null && data.has("rejected") && data.get("rejected").isArray()) {
                    for (JsonNode rej : data.get("rejected")) {
                        String uid = rej.path("userId").asText("");
                        String msg = rej.path("message").asText("Không đủ điều kiện ghi danh");
                        warnings.add("Bỏ qua ứng viên " + uid + ": " + msg);
                    }
                }
            } catch (Exception ex) {
                log.debug("Could not parse acceptedUserIds from recruitment-service response: {}", ex.getMessage());
            }
        } else if (!recOk) {
            acceptedForProfile = List.of();
        }

        boolean profOk = true;
        if (!acceptedForProfile.isEmpty()) {
            Map<String, Object> profBody = new LinkedHashMap<>();
            profBody.put("jobId", command.jobId());
            profBody.put("jobTitle", command.jobTitle());
            profBody.put("companyName", command.companyName());
            profBody.put("batchId", command.iocBatchId());
            profBody.put("batchName", StringUtils.hasText(command.iocBatchName()) ? command.iocBatchName() : command.iocBatchId());
            profBody.put("groupName", StringUtils.hasText(command.groupName()) ? command.groupName() : "Nhóm thực tập nội bộ");
            profBody.put("topicName", StringUtils.hasText(command.topicName()) ? command.topicName() : command.jobTitle());
            profBody.put("mentorId", command.mentorId());
            profBody.put("mentorEmail", command.mentorEmail());
            profBody.put("startDate", command.startDate());
            profBody.put("endDate", command.endDate());
            profBody.put("actorId", command.actorId());
            profBody.put("candidates", acceptedForProfile.stream().map(c -> Map.of(
                    "userId", c.userId(),
                    "email", c.candidateEmail() != null ? c.candidateEmail() : "",
                    "fullName", c.candidateName() != null ? c.candidateName() : ""
            )).toList());

            profOk = postWithRetry(profileClient, "/api/v1/profiles/internal/internships/enroll", profBody,
                    "profile-service", warnings);
        }

        String status = (recOk && profOk) ? "SYNCED" : "PARTIAL_FAILED";
        return new SyncOutcome(status, warnings);
    }

    public SyncOutcome releasePrivateJobInterns(
            UUID jobId,
            String batchId,
            List<UUID> userIds,
            String targetStatus,
            UUID actorId,
            String reason) {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> payload = new LinkedHashMap<>();
        if (jobId != null) payload.put("jobId", jobId);
        if (StringUtils.hasText(batchId)) payload.put("batchId", batchId.trim());
        if (userIds != null && !userIds.isEmpty()) payload.put("userIds", userIds);
        payload.put("targetStatus", StringUtils.hasText(targetStatus) ? targetStatus.trim().toUpperCase(Locale.ROOT) : "CLOSED");
        if (actorId != null) payload.put("actorId", actorId);
        if (StringUtils.hasText(reason)) payload.put("reason", reason.trim());

        boolean recOk = postWithRetry(recruitmentClient, "/api/v1/recruitments/internal/ioc-placements/release", payload,
                "recruitment-service", warnings);
        boolean profOk = postWithRetry(profileClient, "/api/v1/profiles/internal/internships/status", payload,
                "profile-service", warnings);
        return new SyncOutcome((recOk && profOk) ? "SYNCED" : "PARTIAL_FAILED", warnings);
    }

    public SyncOutcome unenrollPrivateJobIntern(UUID jobId, UUID userId, String batchId, UUID actorId, String reason) {
        if (jobId == null || userId == null) {
            return new SyncOutcome("SYNCED", List.of());
        }
        List<String> warnings = new ArrayList<>();

        Map<String, Object> recBody = new LinkedHashMap<>();
        recBody.put("jobId", jobId);
        recBody.put("userId", userId);
        recBody.put("actorId", actorId);
        recBody.put("reason", reason != null ? reason : "Đã gỡ học viên vi phạm theo quyết định phê duyệt");
        boolean recOk = postWithRetry(recruitmentClient, "/api/v1/recruitments/internal/ioc-unenroll", recBody,
                "recruitment-service", warnings);

        Map<String, Object> profBody = new LinkedHashMap<>();
        profBody.put("jobId", jobId);
        profBody.put("userId", userId);
        profBody.put("batchId", batchId);
        profBody.put("reason", reason != null ? reason : "Đã gỡ học viên vi phạm theo quyết định phê duyệt");
        boolean profOk = postWithRetry(profileClient, "/api/v1/profiles/internal/internships/unenroll", profBody,
                "profile-service", warnings);

        String status = (recOk && profOk) ? "SYNCED" : "PARTIAL_FAILED";
        return new SyncOutcome(status, warnings);
    }

    private String postForBodyWithRetry(RestClient client, String uri, Map<String, Object> body, String serviceName, List<String> warnings) {
        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                var spec = client.post()
                        .uri(uri)
                        .contentType(MediaType.APPLICATION_JSON);
                if (StringUtils.hasText(internalServiceToken)) {
                    spec.header("X-Internal-Service-Token", internalServiceToken);
                }
                String res = spec.body(body).retrieve().body(String.class);
                return res != null ? res : "";
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                log.warn("IOC sync 4xx to {} ({}) — no retry: {}", serviceName, uri, ex.getMessage());
                warnings.add("Đồng bộ " + serviceName + " bị từ chối: " + ex.getMessage());
                return null;
            } catch (Exception ex) {
                log.warn("IOC sync attempt {}/{} to {} ({}) failed: {}", attempt, maxAttempts, serviceName, uri, ex.getMessage());
                if (attempt == maxAttempts) {
                    warnings.add("Đồng bộ " + serviceName + " chưa hoàn tất: " + ex.getMessage());
                }
            }
        }
        return null;
    }

    private boolean postWithRetry(RestClient client, String uri, Map<String, Object> body, String serviceName, List<String> warnings) {
        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                var spec = client.post()
                        .uri(uri)
                        .contentType(MediaType.APPLICATION_JSON);
                if (StringUtils.hasText(internalServiceToken)) {
                    spec.header("X-Internal-Service-Token", internalServiceToken);
                }
                spec.body(body).retrieve().toBodilessEntity();
                return true;
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                log.warn("IOC sync 4xx to {} ({}) — no retry: {}", serviceName, uri, ex.getMessage());
                warnings.add("Đồng bộ " + serviceName + " bị từ chối: " + ex.getMessage());
                return false;
            } catch (Exception ex) {
                log.warn("IOC sync attempt {}/{} to {} ({}) failed: {}", attempt, maxAttempts, serviceName, uri, ex.getMessage());
                if (attempt == maxAttempts) {
                    warnings.add("Đồng bộ " + serviceName + " chưa hoàn tất: " + ex.getMessage());
                }
            }
        }
        return false;
    }

    public List<CandidateLookupDto> searchCandidates(String keyword) {
        try {
            var spec = profileClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/profiles/internal/candidates/search")
                            .queryParam("keyword", keyword != null ? keyword.trim() : "")
                            .build());
            if (StringUtils.hasText(internalServiceToken)) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String raw = spec.retrieve().body(String.class);
            if (!StringUtils.hasText(raw)) return List.of();
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data == null || !data.isArray()) return List.of();
            List<CandidateLookupDto> list = new ArrayList<>();
            for (JsonNode n : data) {
                String uid = text(n, "userId");
                if (!StringUtils.hasText(uid)) continue;
                try {
                    list.add(new CandidateLookupDto(
                            UUID.fromString(uid),
                            text(n, "fullName"),
                            text(n, "email"),
                            text(n, "classCode")
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return list;
        } catch (Exception ex) {
            log.warn("Không tra cứu được danh sách ứng viên từ profile-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public Map<UUID, CandidateLookupDto> getCandidatesBatch(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        try {
            var spec = profileClient.post()
                    .uri("/api/v1/profiles/internal/candidates/batch")
                    .contentType(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String raw = spec.body(new ArrayList<>(userIds)).retrieve().body(String.class);
            if (!StringUtils.hasText(raw)) return Map.of();
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data == null || !data.isArray()) return Map.of();
            Map<UUID, CandidateLookupDto> map = new HashMap<>();
            for (JsonNode n : data) {
                String uid = text(n, "userId");
                if (!StringUtils.hasText(uid)) continue;
                try {
                    UUID id = UUID.fromString(uid);
                    map.put(id, new CandidateLookupDto(id, text(n, "fullName"), text(n, "email"), text(n, "classCode")));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return map;
        } catch (Exception ex) {
            log.warn("Không lấy được batch thông tin ứng viên từ profile-service: {}", ex.getMessage());
            return Map.of();
        }
    }

    public List<IocBatchOptionDto> fetchIocBatches() {
        try {
            var spec = recruitmentClient.get().uri("/api/v1/recruitments/internal/ioc-batches");
            if (StringUtils.hasText(internalServiceToken)) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String raw = spec.retrieve().body(String.class);
            if (StringUtils.hasText(raw)) {
                JsonNode root = objectMapper.readTree(raw);
                JsonNode data = root.has("data") ? root.get("data") : root;
                if (data != null && data.isArray()) {
                    List<IocBatchOptionDto> result = new ArrayList<>();
                    for (JsonNode n : data) {
                        String id = text(n, "id");
                        if (!StringUtils.hasText(id)) id = text(n, "batchId");
                        if (!StringUtils.hasText(id)) continue;
                        String name = text(n, "name");
                        String startDate = text(n, "startDate");
                        String endDate = text(n, "endDate");
                        Integer durationWeeks = n.hasNonNull("durationWeeks")
                                ? n.get("durationWeeks").asInt()
                                : IocBatchOptionDto.computeDurationWeeks(startDate, endDate);
                        result.add(new IocBatchOptionDto(
                                id,
                                StringUtils.hasText(name) ? name : id,
                                text(n, "status"),
                                startDate,
                                endDate,
                                durationWeeks
                        ));
                    }
                    if (!result.isEmpty()) {
                        return result;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Fallback danh sách đợt IOC mặc định do recruitment-service chưa phản hồi: {}", ex.getMessage());
        }
        return List.of(
                new IocBatchOptionDto("IOC-2026-B1", "Đợt thực tập IOC Mùa Thu 2026", "IN_PROGRESS", "2026-09-15", "2026-12-07", 12),
                new IocBatchOptionDto("IOC-2026-B2", "Đợt thực tập IOC Mùa Đông 2026", "OPEN", "2026-12-15", "2027-03-08", 12)
        );
    }

    public Map<UUID, ActiveInternshipMatch> findActiveInternships(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> distinctIds = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        try {
            var spec = recruitmentClient.post()
                    .uri("/api/v1/recruitments/internal/candidates/active-internships/check")
                    .contentType(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            String raw = spec.body(Map.of("userIds", distinctIds))
                    .retrieve()
                    .body(String.class);
            if (!StringUtils.hasText(raw)) {
                return Map.of();
            }
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data == null || !data.isArray()) {
                return Map.of();
            }
            Map<UUID, ActiveInternshipMatch> result = new LinkedHashMap<>();
            for (JsonNode n : data) {
                String uidStr = text(n, "userId");
                if (!StringUtils.hasText(uidStr)) {
                    continue;
                }
                UUID uid = UUID.fromString(uidStr);
                String jobIdStr = text(n, "jobId");
                UUID jobId = StringUtils.hasText(jobIdStr) ? UUID.fromString(jobIdStr) : null;
                result.put(uid, new ActiveInternshipMatch(
                        uid,
                        jobId,
                        text(n, "jobTitle"),
                        text(n, "batchId"),
                        text(n, "source")));
            }
            return result;
        } catch (Exception ex) {
            log.warn("Không thể kiểm tra danh sách thực tập đang hoạt động từ recruitment-service: {}", ex.getMessage());
            return Map.of();
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String val = node.get(field).asText();
        return val != null && !val.isBlank() ? val.trim() : null;
    }
}
