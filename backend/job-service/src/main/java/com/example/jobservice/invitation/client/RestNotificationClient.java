package com.example.jobservice.invitation.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.*;

@Component
public class RestNotificationClient implements NotificationClient {
 private static final Logger log=LoggerFactory.getLogger(RestNotificationClient.class);
 private final RestClient rest;
 private final ObjectMapper mapper;
 private final String internalServiceToken;

 @Autowired
 public RestNotificationClient(
   @Value("${notification.base-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String baseUrl,
   ObjectMapper mapper,
   @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
  SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
  factory.setConnectTimeout(2000);
  factory.setReadTimeout(4000);
  this.rest = RestClient.builder()
    .requestFactory(factory)
    .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
    .baseUrl(baseUrl)
    .build();
  this.mapper = mapper;
  this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
 }

 public RestNotificationClient(String baseUrl, ObjectMapper mapper) {
  this(baseUrl, mapper, "");
 }

 @Override
 public void sendJobInvitation(UUID candidateId, UUID invitationId, UUID jobId, String companyName, String jobTitle) {
  if (candidateId == null) return;
  Map<String, Object> meta = new LinkedHashMap<>();
  meta.put("kind", "JOB_INVITATION");
  if (invitationId != null) meta.put("invitationId", invitationId.toString());
  if (jobId != null) meta.put("jobId", jobId.toString());
  String idemKey = invitationId != null ? "job-invitation:" + invitationId : null;
  sendNotification(
   candidateId,
   "CANDIDATE",
   "JOB_INVITATION",
   "Lời mời ứng tuyển",
   "Công ty " + companyName + " đã mời bạn ứng tuyển vị trí " + jobTitle,
   "/candidate/invitations",
   meta,
   idemKey
  );
 }

 @Override
 public void sendSystemNotification(UUID userId, String title, String body, String actionUrl, Map<String, Object> metadata) {
  if (userId == null) return;
  String inferredType = inferNotificationType(metadata, actionUrl);
  String inferredRole = inferRecipientRole(actionUrl);
  sendNotification(userId, inferredRole, inferredType, title, body, actionUrl, metadata, null);
 }

 @Override
 public void sendJobPendingNotification(UUID recipientId, UUID jobId, String companyName, String jobTitle) {
  if (recipientId == null || jobId == null) return;
  sendNotification(
   recipientId,
   "STAFF",
   "JOB_SUBMITTED",
   "Có tin tuyển dụng mới chờ duyệt",
   "Doanh nghiệp " + companyName + " vừa gửi duyệt tin tuyển dụng: " + jobTitle,
   "/staff/jobs/" + jobId,
   Map.of("kind", "JOB_PENDING_REVIEW", "jobId", jobId.toString()),
   "job-pending:" + jobId + ":" + recipientId
  );
 }

 @Override
 public void sendNotification(
   UUID userId,
   String recipientRole,
   String type,
   String title,
   String body,
   String actionUrl,
   Map<String, Object> metadata,
   String idempotencyKey) {
  if (userId == null) return;
  try {
   Map<String, Object> req = new LinkedHashMap<>();
   req.put("userId", userId.toString());
   if (recipientRole != null && !recipientRole.isBlank()) {
    req.put("recipientRole", recipientRole.trim().toUpperCase(Locale.ROOT));
   }
   req.put("type", (type != null && !type.isBlank()) ? type.trim().toUpperCase(Locale.ROOT) : "SYSTEM_ANNOUNCEMENT");
   req.put("title", title != null ? title : "Thông báo hệ thống");
   req.put("body", body != null ? body : "");
   if (actionUrl != null && !actionUrl.isBlank()) {
    req.put("actionUrl", actionUrl);
   }
   if (metadata != null && !metadata.isEmpty()) {
    req.put("metadata", mapper.writeValueAsString(metadata));
   }
   if (idempotencyKey != null && !idempotencyKey.isBlank()) {
    req.put("idempotencyKey", idempotencyKey.trim());
   }
   postInternalNotificationWithRetry(req);
  } catch (Exception e) {
   log.warn("Gửi thông báo thất bại cho userId={}, type={}: {}", userId, type, e.getMessage());
  }
 }

 private String inferNotificationType(Map<String, Object> metadata, String actionUrl) {
  String kind = metadata != null && metadata.get("kind") != null
   ? String.valueOf(metadata.get("kind")).trim().toUpperCase(Locale.ROOT)
   : "";
  if (kind.startsWith("INTERNAL_PROPOSAL") || kind.startsWith("STAFF_PRIVATE_JD") || "PRIVATE_JD_ASSIGNED".equals(kind)) {
   return "INTERNAL_PROPOSAL";
  }
  if ("PRIVATE_JD_ENROLLED".equals(kind) || kind.startsWith("INTERNSHIP_")) {
   return "INTERNSHIP_PLACEMENT";
  }
  if (kind.startsWith("JOB_INVITATION")) {
   return "JOB_INVITATION";
  }
  if ("JOB_PENDING_REVIEW".equals(kind)) {
   return "JOB_SUBMITTED";
  }
  if (kind.startsWith("JOB_")) {
   return "JOB_REVIEWED";
  }
  if (kind.startsWith("INTERN_COMPLAINT") || kind.startsWith("RESTRICTION_")) {
   return "INTERN_COMPLAINT";
  }
  if (kind.startsWith("COMPANY_") || kind.startsWith("ACCOUNT_")) {
   return "ACCOUNT_SECURITY";
  }
  if (actionUrl != null && actionUrl.contains("internal-proposals")) {
   return "INTERNAL_PROPOSAL";
  }
  return "SYSTEM_ANNOUNCEMENT";
 }

 private String inferRecipientRole(String actionUrl) {
  if (actionUrl == null || actionUrl.isBlank()) return null;
  String lower = actionUrl.trim().toLowerCase(Locale.ROOT);
  if (lower.startsWith("/hr/")) return "HR";
  if (lower.startsWith("/mentor/")) return "MENTOR";
  if (lower.startsWith("/staff/")) return "STAFF";
  if (lower.startsWith("/admin/")) return "ADMIN";
  if (lower.startsWith("/candidate/") || lower.startsWith("/profile/")) return "CANDIDATE";
  return null;
 }

 private void postInternalNotificationWithRetry(Map<String, Object> req) {
  int maxAttempts = 3;
  long[] backoffMs = {150L, 350L};
  RuntimeException lastEx = null;
  for (int attempt = 1; attempt <= maxAttempts; attempt++) {
   try {
    postInternalNotification(req);
    return;
   } catch (org.springframework.web.client.HttpClientErrorException e) {
    // 4xx là lỗi payload/validation, không retry
    throw e;
   } catch (RuntimeException e) {
    lastEx = e;
    if (attempt < maxAttempts) {
     try {
      Thread.sleep(backoffMs[attempt - 1]);
     } catch (InterruptedException ie) {
      Thread.currentThread().interrupt();
      throw e;
     }
    }
   }
  }
  if (lastEx != null) {
   throw lastEx;
  }
 }

 private void postInternalNotification(Map<String, Object> req) {
  var spec = rest.post().uri("/api/v1/notifications/internal/send");
  if (!internalServiceToken.isBlank()) {
   spec = spec.header("X-Internal-Service-Token", internalServiceToken);
  }
  spec.body(req).retrieve().toBodilessEntity();
 }

 @Override
 public Set<UUID> getOnlineUserIds(Collection<UUID> userIds) {
  if (userIds == null || userIds.isEmpty()) {
   return Set.of();
  }
  try {
   List<String> idStrings = userIds.stream()
     .filter(Objects::nonNull)
     .map(UUID::toString)
     .distinct()
     .toList();
   if (idStrings.isEmpty()) {
    return Set.of();
   }
   var spec = rest.post().uri("/api/v1/notifications/internal/online-users");
   if (!internalServiceToken.isBlank()) {
    spec = spec.header("X-Internal-Service-Token", internalServiceToken);
   }
   String body = spec.body(Map.of("userIds", idStrings)).retrieve().body(String.class);
   if (body == null || body.isBlank()) {
    return Set.of();
   }
   JsonNode root = mapper.readTree(body);
   JsonNode data = root.get("data");
   if (data == null || !data.isArray()) {
    return Set.of();
   }
   Set<UUID> online = new LinkedHashSet<>();
   for (JsonNode item : data) {
    if (item != null && item.isTextual()) {
     try {
      online.add(UUID.fromString(item.asText().trim()));
     } catch (IllegalArgumentException ignored) {
     }
    }
   }
   return online;
  } catch (Exception e) {
   log.debug("Không lấy được trạng thái online từ notification-service: {}", e.getMessage());
   return Set.of();
  }
 }
}

