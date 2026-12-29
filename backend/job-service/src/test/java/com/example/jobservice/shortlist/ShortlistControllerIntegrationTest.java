package com.example.jobservice.shortlist;

import com.example.jobservice.candidatesearch.client.StubPublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.company.domain.*;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import com.example.jobservice.shortlist.domain.JobShortlistRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.*;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @ActiveProfiles("test")
class ShortlistControllerIntegrationTest {
 @Autowired WebApplicationContext context; @Autowired CompanyRepository companies; @Autowired JobRepository jobs; @Autowired JobSkillRepository jobSkills;
 @Autowired JobShortlistRepository shortlists; @Autowired JobInvitationRepository invitations; @Autowired StubPublicCandidateClient publicCandidates; @Autowired JwtTokenProvider tokens;
 private MockMvc mvc; private UUID companyA,candidateA; private String hrA;
 @BeforeEach void setup(){mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();invitations.deleteAll();shortlists.deleteAll();Company a=companies.findByTaxCode("DN03A").orElseGet(()->{Company c=new Company();c.setName("DN03 A");c.setTaxCode("DN03A");return companies.save(c);});companyA=a.getId();a.setStatus(CompanyStatus.ACTIVE);companies.save(a);hrA="Bearer "+tokens.generateToken(UserPrincipal.of(UUID.randomUUID(),"hra@test","HR A","ROLE_HR",companyA));candidateA=UUID.randomUUID();publicCandidates.clear();}
 private Job approvedJob(){Job j=new Job();j.setCompanyId(companyA);j.setTitle("Invite job");j.setPosition("Invite job");j.setLevel(JobLevel.JUNIOR);j.setType(JobType.FULLTIME);j.setQuantity(1);j.setCity("Ha Noi");j.setWorkMode(WorkMode.ONSITE);j.setDeadline(LocalDate.now().plusDays(30));j.setStatus(JobStatus.APPROVED);j.setCreatedBy("test");j=jobs.save(j);jobSkills.save(new JobSkill(j.getId(),"skill-java","JAVA","Java",true,60));return j;}
 @Test void duplicateInviteAndShortlistIdempotent() throws Exception{publicCandidates.setCandidates(List.of(new PublicCandidate(candidateA,"Ứng viên A","/a.png","Java Dev","Fresher",List.of(new CandidateSkillScore("skill-java","JAVA","Java",80,null)))));Job job=approvedJob();mvc.perform(post("/api/v1/jobs/"+job.getId()+"/shortlist/"+candidateA).header("Authorization",hrA)).andExpect(status().isOk());mvc.perform(post("/api/v1/jobs/"+job.getId()+"/shortlist/"+candidateA).header("Authorization",hrA)).andExpect(status().isOk());mvc.perform(post("/api/v1/jobs/"+job.getId()+"/invitations/"+candidateA).header("Authorization",hrA).contentType("application/json").content("{\"message\":\"Mời bạn\"}")).andExpect(status().isCreated());mvc.perform(post("/api/v1/jobs/"+job.getId()+"/invitations/"+candidateA).header("Authorization",hrA).contentType("application/json").content("{}")).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("đã được mời")));}
 @Test void closedAndExpiredJobsAllowListShortlistReadOnlyWhileBlockingMutations() throws Exception{publicCandidates.setCandidates(List.of(new PublicCandidate(candidateA,"Ứng viên A","/a.png","Java Dev","Fresher",List.of(new CandidateSkillScore("skill-java","JAVA","Java",80,null)))));Job job=approvedJob();mvc.perform(post("/api/v1/jobs/"+job.getId()+"/shortlist/"+candidateA).header("Authorization",hrA)).andExpect(status().isOk());
  for(JobStatus status:List.of(JobStatus.EXPIRED,JobStatus.CLOSED)){job.setStatus(status);job=jobs.save(job);mvc.perform(get("/api/v1/jobs/"+job.getId()+"/shortlist").header("Authorization",hrA)).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].userId").value(candidateA.toString()));mvc.perform(post("/api/v1/jobs/"+job.getId()+"/shortlist/"+UUID.randomUUID()).header("Authorization",hrA)).andExpect(status().isForbidden());mvc.perform(delete("/api/v1/jobs/"+job.getId()+"/shortlist/"+candidateA).header("Authorization",hrA)).andExpect(status().isForbidden());}}
}

