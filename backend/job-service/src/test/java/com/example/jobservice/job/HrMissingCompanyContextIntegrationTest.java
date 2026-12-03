package com.example.jobservice.job;

import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class HrMissingCompanyContextIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private MockMvc mockMvc;
    private String hrTokenWithoutCompany;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();

        hrTokenWithoutCompany = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(
                        UUID.randomUUID(),
                        "hr-nocompany@rikkeijobs.test",
                        "HR Without Company",
                        "ROLE_HR",
                        null));
    }

    @Test
    void listMyJobsReturns400MissingCompanyContextWhenCompanyIdIsNull() throws Exception {
        mockMvc.perform(get("/api/v1/companies/me/jobs")
                        .header("Authorization", hrTokenWithoutCompany))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.data.code").value("MISSING_COMPANY_CONTEXT"));
    }

    @Test
    void hrJobsAliasReturns400MissingCompanyContextWhenCompanyIdIsNull() throws Exception {
        mockMvc.perform(get("/api/v1/hr/jobs")
                        .header("Authorization", hrTokenWithoutCompany))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.data.code").value("MISSING_COMPANY_CONTEXT"));
    }

    @Test
    void createJobReturns400MissingCompanyContextWhenCompanyIdIsNull() throws Exception {
        String payload = """
                {
                  "title": "Java Developer",
                  "position": "Backend Developer",
                  "level": "JUNIOR",
                  "type": "FULLTIME",
                  "quantity": 1,
                  "workMode": "ONSITE",
                  "deadline": "%s"
                }
                """.formatted(LocalDate.now().plusDays(10));

        mockMvc.perform(post("/api/v1/jobs")
                        .header("Authorization", hrTokenWithoutCompany)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.data.code").value("MISSING_COMPANY_CONTEXT"));
    }
}
