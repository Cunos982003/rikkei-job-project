package com.example.jobservice.candidatesearch.client;

import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.fasterxml.jackson.databind.JsonNode; import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*; import org.springframework.beans.factory.annotation.*; import org.springframework.http.*; import org.springframework.stereotype.Component; import org.springframework.web.client.RestClient;
import java.net.http.HttpClient; import java.time.Duration; import java.util.*;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="candidate.skills.stub", havingValue="false", matchIfMissing=true)
public class RestPublicCandidateClient implements PublicCandidateClient {
 private static final Logger log=LoggerFactory.getLogger(RestPublicCandidateClient.class);

 private final RestClient restClient; private final ObjectMapper mapper;
 public RestPublicCandidateClient(@Value("${candidate.skills.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}")String baseUrl,@Autowired(required=false)ObjectMapper mapper){this.restClient=RestClient.builder().baseUrl(baseUrl).build();this.mapper=mapper!=null?mapper:new ObjectMapper().findAndRegisterModules();}
 @Override public List<PublicCandidate> search(List<String> skillCodes,int page,int size){try{String skills=skillCodes==null||skillCodes.isEmpty()?null:String.join(",",skillCodes);org.springframework.web.client.RestClient.RequestHeadersSpec<?> spec=restClient.get().uri(u->{var b=u.path("/api/v1/profiles/internal/public-candidates");if(skills!=null)b=b.queryParam("skillCodes",skills);return b.queryParam("page",page).queryParam("size",size).build();}).accept(MediaType.APPLICATION_JSON);var attrs=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();if(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes servletAttrs){String auth=servletAttrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);if(auth!=null&&!auth.isBlank())spec=spec.header(HttpHeaders.AUTHORIZATION,auth);}String body=spec.retrieve().body(String.class);return parse(body);}catch(Exception e){log.warn("Không thể tìm ứng viên public từ profile-service: {}",e.getMessage());return List.of();}}
 private List<PublicCandidate> parse(String body){try{JsonNode root=mapper.readTree(body);JsonNode data=root!=null&&root.has("data")?root.get("data"):root;if(data==null||data.isNull())return List.of();JsonNode arr=data.isObject()&&data.has("items")?data.get("items"):(data.isObject()&&data.has("content")?data.get("content"):(data.isArray()?data:null));if(arr==null||!arr.isArray())return List.of();List<PublicCandidate> out=new ArrayList<>();for(JsonNode n:arr){UUID uid=n.hasNonNull("userId")?UUID.fromString(n.get("userId").asText()):null;if(uid==null)continue;List<CandidateSkillScore> skills=new ArrayList<>();if(n.has("skills")&&n.get("skills").isArray())for(JsonNode s:n.get("skills")){skills.add(new CandidateSkillScore(s.has("id")?s.get("id").asText():null,s.has("code")?s.get("code").asText():null,s.has("name")?s.get("name").asText():null,s.has("verifiedScore")&&s.get("verifiedScore").isNumber()?s.get("verifiedScore").asInt():null,null));}out.add(new PublicCandidate(uid,n.path("fullName").asText(null),n.path("avatarUrl").asText(null),n.path("title").asText(null),n.path("program").asText(null),skills));}return out;}catch(Exception e){log.warn("Không parse được danh sách ứng viên public: {}",e.getMessage());return List.of();}}
}
