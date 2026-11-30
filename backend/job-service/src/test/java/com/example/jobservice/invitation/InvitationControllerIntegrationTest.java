package com.example.jobservice.invitation;

import com.example.jobservice.company.domain.*;
import com.example.jobservice.invitation.domain.JobInvitation;
import com.example.jobservice.invitation.domain.JobInvitationRepository;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @ActiveProfiles("test")
class InvitationControllerIntegrationTest {
 @Autowired WebApplicationContext context; @Autowired CompanyRepository companies; @Autowired JobRepository jobs; @Autowired JobInvitationRepository invitations; @Autowired JwtTokenProvider tokens;
 private MockMvc mvc; private UUID companyA,candidateA,candidateB; private String candidateToken;
 @BeforeEach void setup(){mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();invitations.deleteAll();Company a=companies.findByTaxCode("DN03A").orElseGet(()->{Company c=new Company();c.setName("DN03 A");c.setTaxCode("DN03A");return companies.save(c);});companyA=a.getId();a.setStatus(CompanyStatus.ACTIVE);companies.save(a);candidateA=UUID.randomUUID();candidateB=UUID.randomUUID();candidateToken="Bearer "+tokens.generateToken(UserPrincipal.of(candidateA,"cand@test","Candidate","ROLE_CANDIDATE",null));}
 private Job approvedJob(){Job j=new Job();j.setCompanyId(companyA);j.setTitle("Decline Job");j.setPosition("Decline Job");j.setLevel(JobLevel.JUNIOR);j.setType(JobType.FULLTIME);j.setQuantity(1);j.setCity("Ha Noi");j.setWorkMode(WorkMode.ONSITE);j.setDeadline(LocalDate.now().plusDays(30));j.setStatus(JobStatus.APPROVED);j.setCreatedBy("test");return jobs.save(j);}
 @Test void declineOwnInvitationOnly() throws Exception{Job job=approvedJob();JobInvitation inv=invitations.save(new JobInvitation(job.getId(),companyA,candidateA,"Mời"));mvc.perform(post("/api/v1/jobs/me/invitations/"+inv.getId()+"/decline").header("Authorization",candidateToken)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DECLINED"));mvc.perform(post("/api/v1/jobs/me/invitations/"+inv.getId()+"/decline").header("Authorization",candidateToken)).andExpect(status().isConflict());String other="Bearer "+tokens.generateToken(UserPrincipal.of(candidateB,"b@test","B","ROLE_CANDIDATE",null));JobInvitation pending=invitations.save(new JobInvitation(job.getId(),companyA,candidateA,"Mời khác"));mvc.perform(post("/api/v1/jobs/me/invitations/"+pending.getId()+"/decline").header("Authorization",other)).andExpect(status().isNotFound());}
}

