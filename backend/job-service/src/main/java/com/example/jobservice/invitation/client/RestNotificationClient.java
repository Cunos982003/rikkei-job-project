package com.example.jobservice.invitation.client;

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
  this.rest = RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build();
  this.mapper = mapper;
  this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
 }

 public RestNotificationClient(String baseUrl, ObjectMapper mapper) {
  this(baseUrl, mapper, "");
 }

 @Override
 public void sendJobInvitation(UUID candidateId, UUID invitationId, UUID jobId, String companyName, String jobTitle) {
  if (candidateId == null) return;
  try {
   Map<String, Object> req = new LinkedHashMap<>();
   req.put("userId", candidateId.toString());
   req.put("type", "SYSTEM_ANNOUNCEMENT");
   req.put("title", "Lời mời ứng tuyển");
   req.put("body", "Công ty " + companyName + " đã mời bạn ứng tuyển vị trí " + jobTitle);
   req.put("actionUrl", "/candidate/invitations");
   req.put("metadata", mapper.writeValueAsString(Map.of("kind", "JOB_INVITATION", "invitationId", invitationId.toString(), "jobId", jobId.toString())));
   postInternalNotification(req);
  } catch (Exception e) {
   log.warn("Gửi thông báo lời mời thất bại, nhưng lời mời vẫn được tạo: invitationId={}, error={}", invitationId, e.getMessage());
  }
 }

 @Override
 public void sendSystemNotification(UUID userId, String title, String body, String actionUrl, Map<String, Object> metadata) {
  if (userId == null) return;
  try {
   Map<String, Object> req = new LinkedHashMap<>();
   req.put("userId", userId.toString());
   req.put("type", "SYSTEM_ANNOUNCEMENT");
   req.put("title", title != null ? title : "Thông báo hệ thống");
   req.put("body", body != null ? body : "");
   if (actionUrl != null && !actionUrl.isBlank()) {
    req.put("actionUrl", actionUrl);
   }
   if (metadata != null && !metadata.isEmpty()) {
    req.put("metadata", mapper.writeValueAsString(metadata));
   }
   postInternalNotification(req);
  } catch (Exception e) {
   log.warn("Gửi thông báo hệ thống thất bại cho userId={}: {}", userId, e.getMessage());
  }
 }

 @Override
 public void sendJobPendingNotification(UUID recipientId, UUID jobId, String companyName, String jobTitle) {
  if (recipientId == null || jobId == null) return;
  try {
   Map<String, Object> req = new LinkedHashMap<>();
   req.put("userId", recipientId.toString());
   req.put("type", "SYSTEM_ANNOUNCEMENT");
   req.put("title", "Có tin tuyển dụng mới chờ duyệt");
   req.put("body", "Doanh nghiệp " + companyName + " vừa gửi duyệt tin tuyển dụng: " + jobTitle);
   req.put("actionUrl", "/staff/jobs");
   req.put("metadata", mapper.writeValueAsString(Map.of("kind", "JOB_PENDING_REVIEW", "jobId", jobId.toString())));
   postInternalNotification(req);
  } catch (Exception e) {
   log.warn("Gửi thông báo duyệt JD thất bại: recipientId={}, jobId={}, error={}", recipientId, jobId, e.getMessage());
  }
 }

 private void postInternalNotification(Map<String, Object> req) {
  var spec = rest.post().uri("/api/v1/notifications/internal/send");
  if (!internalServiceToken.isBlank()) {
   spec = spec.header("X-Internal-Service-Token", internalServiceToken);
  }
  spec.body(req).retrieve().toBodilessEntity();
 }
}

