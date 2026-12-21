package com.example.jobservice.invitation.client;

import com.fasterxml.jackson.databind.*; import org.slf4j.*; import org.springframework.beans.factory.annotation.Value; import org.springframework.http.client.SimpleClientHttpRequestFactory; import org.springframework.stereotype.Component; import org.springframework.web.client.RestClient; import org.springframework.http.HttpHeaders;
import java.util.*;
@Component
public class RestRecruitmentSyncClient implements RecruitmentSyncClient{
 private static final Logger log=LoggerFactory.getLogger(RestRecruitmentSyncClient.class);private final RestClient rest;private final ObjectMapper mapper;
 public RestRecruitmentSyncClient(@Value("${recruitment.base-url:${RECRUITMENT_SERVICE_URL:http://localhost:8086}}")String baseUrl,ObjectMapper mapper){SimpleClientHttpRequestFactory factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(3000);factory.setReadTimeout(5000);this.rest=RestClient.builder().requestFactory(factory).requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor()).baseUrl(baseUrl).build();this.mapper=mapper;}
 @Override public Set<UUID> appliedJobIds(String authorization){Set<UUID> ids=new HashSet<>();try{RestClient.RequestHeadersSpec<?> spec=rest.get().uri("/api/v1/me/recruitments");if(authorization!=null&&!authorization.isBlank())spec=spec.header(HttpHeaders.AUTHORIZATION,authorization);String body=spec.retrieve().body(String.class);JsonNode root=mapper.readTree(body);JsonNode data=root!=null&&root.has("data")?root.get("data"):root;if(data!=null&&data.isArray())for(JsonNode n:data){String status=n.hasNonNull("status")?n.get("status").asText():"";if("WITHDRAWN".equalsIgnoreCase(status))continue;if(n.hasNonNull("jobId"))ids.add(UUID.fromString(n.get("jobId").asText()));}}catch(Exception e){log.warn("Không đồng bộ được recruitment: {}",e.getMessage());}return ids;}
}

