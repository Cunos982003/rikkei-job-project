package com.example.jobservice.candidatesearch;

import com.example.jobservice.candidatesearch.client.StubPublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.company.domain.*;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillScore;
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
import java.util.*;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @ActiveProfiles("test")
class CandidateSearchControllerIntegrationTest {
 @Autowired WebApplicationContext context; @Autowired CompanyRepository companies; @Autowired JobRepository jobs; @Autowired JobSkillRepository jobSkills;
 @Autowired StubPublicCandidateClient publicCandidates; @Autowired JwtTokenProvider tokens;
 private MockMvc mvc; private UUID companyA,companyB,candidateA,candidateB; private String hrA;
 @BeforeEach void setup(){mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();Company a=companies.findByTaxCode("DN03A").orElseGet(()->{Company c=new Company();c.setName("DN03 A");c.setTaxCode("DN03A");return companies.save(c);});Company b=companies.findByTaxCode("DN03B").orElseGet(()->{Company c=new Company();c.setName("DN03 B");c.setTaxCode("DN03B");return companies.save(c);});companyA=a.getId();companyB=b.getId();a.setStatus(CompanyStatus.ACTIVE);b.setStatus(CompanyStatus.ACTIVE);companies.save(a);companies.save(b);hrA="Bearer "+tokens.generateToken(UserPrincipal.of(UUID.randomUUID(),"hra@test","HR A","ROLE_HR",companyA));candidateA=UUID.randomUUID();candidateB=UUID.randomUUID();publicCandidates.clear();}
 private Job approvedJob(UUID company,String title){Job j=new Job();j.setCompanyId(company);j.setTitle(title);j.setPosition(title);j.setLevel(JobLevel.JUNIOR);j.setType(JobType.FULLTIME);j.setQuantity(1);j.setCity("Ha Noi");j.setWorkMode(WorkMode.ONSITE);j.setDeadline(LocalDate.now().plusDays(30));j.setStatus(JobStatus.APPROVED);j.setCreatedBy("test");j=jobs.save(j);jobSkills.save(new JobSkill(j.getId(),"skill-java","JAVA","Java",true,60));jobSkills.save(new JobSkill(j.getId(),"skill-sql","SQL","SQL",false,40));return j;}
 private void setCandidates(){publicCandidates.setCandidates(List.of(new PublicCandidate(candidateA,"Ứng viên A","/a.png","Java Dev","Fresher",List.of(new CandidateSkillScore("skill-java","JAVA","Java",80,null),new CandidateSkillScore("skill-sql","SQL","SQL",50,null))),new PublicCandidate(candidateB,"Ứng viên B","/b.png","SQL Dev","Junior",List.of(new CandidateSkillScore("skill-java","JAVA","Java",40,null),new CandidateSkillScore("skill-sql","SQL","SQL",30,null)))));}
 @Test void crossCompanyAndLockedCompany() throws Exception{Job own=approvedJob(companyA,"Own");Job other=approvedJob(companyB,"Other");mvc.perform(get("/api/v1/jobs/"+other.getId()+"/candidates").header("Authorization",hrA)).andExpect(status().isNotFound());Company a=companies.findById(companyA).orElseThrow();a.setStatus(CompanyStatus.LOCKED);companies.save(a);mvc.perform(post("/api/v1/jobs/"+own.getId()+"/shortlist/"+candidateA).header("Authorization",hrA)).andExpect(status().isForbidden());}
 @Test void candidateSearchSortFilterAndNoContact() throws Exception{setCandidates();Job job=approvedJob(companyA,"Java Job");mvc.perform(get("/api/v1/jobs/"+job.getId()+"/candidates").header("Authorization",hrA)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].score").value(100.0)).andExpect(jsonPath("$.data.items[0].userId").value(candidateA.toString())).andExpect(jsonPath("$.data.items[0].email").doesNotExist()).andExpect(jsonPath("$.data.items[0].phone").doesNotExist());mvc.perform(get("/api/v1/jobs/"+job.getId()+"/candidates").queryParam("minScore","110").header("Authorization",hrA)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(0));}
}

