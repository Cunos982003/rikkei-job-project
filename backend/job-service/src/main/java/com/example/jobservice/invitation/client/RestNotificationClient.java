package com.example.jobservice.invitation.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Component; import org.springframework.web.client.RestClient;
import java.util.*;

@Component
public class RestNotificationClient implements NotificationClient {
 private static final Logger log=LoggerFactory.getLogger(RestNotificationClient.class); private final RestClient rest; private final ObjectMapper mapper;
 public RestNotificationClient(@Value("${notification.base-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}")String baseUrl,ObjectMapper mapper){this.rest=RestClient.builder().baseUrl(baseUrl).build();this.mapper=mapper;}
 @Override public void sendJobInvitation(UUID candidateId, UUID invitationId, UUID jobId, String companyName, String jobTitle){try{Map<String,Object> req=new LinkedHashMap<>();req.put("userId",candidateId.toString());req.put("type","SYSTEM_ANNOUNCEMENT");req.put("title","Lời mời ứng tuyển");req.put("body","Công ty "+companyName+" đã mời bạn ứng tuyển vị trí "+jobTitle);req.put("actionUrl","/candidate/invitations");req.put("metadata",mapper.writeValueAsString(Map.of("kind","JOB_INVITATION","invitationId",invitationId.toString(),"jobId",jobId.toString())));rest.post().uri("/api/v1/notifications/internal/send").body(req).retrieve().toBodilessEntity();}catch(Exception e){log.warn("Gửi thông báo lời mời thất bại, nhưng lời mời vẫn được tạo: invitationId={}, error={}",invitationId,e.getMessage());}}
}

