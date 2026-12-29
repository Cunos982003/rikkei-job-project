package com.example.learningservice.controller;

import com.example.learningservice.model.entity.CandidateProfile;
import com.example.learningservice.repository.CandidateProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:internal_learning_erasure_test_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.internal.service-token=secret-tok",
        "INTERNAL_SERVICE_TOKEN="
})
@ActiveProfiles("test")
class InternalLearningErasureControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private CandidateProfileRepository candidateProfileRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        candidateProfileRepository.deleteAll();
    }

    @Test
    @DisplayName("DELETE /api/v1/learning/internal/{userId}/erasure resolves app.internal.service-token and returns 200")
    void eraseUserLearningData_withAppInternalServiceTokenProperty_returns200AndDeletesUserRows() throws Exception {
        UUID targetUserId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        candidateProfileRepository.save(CandidateProfile.builder()
                .userId(targetUserId)
                .fullName("Target Candidate")
                .email("target@rikkei.vn")
                .createdAt(Instant.now())
                .build());
        candidateProfileRepository.save(CandidateProfile.builder()
                .userId(otherUserId)
                .fullName("Other Candidate")
                .email("other@rikkei.vn")
                .createdAt(Instant.now())
                .build());

        mockMvc.perform(delete("/api/v1/learning/internal/{userId}/erasure", targetUserId)
                        .header("X-Internal-Service-Token", "secret-tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.statusCode", is(200)))
                .andExpect(jsonPath("$.message", is("Đã xóa dữ liệu học tập của người dùng")));

        assertThat(candidateProfileRepository.findById(targetUserId)).isEmpty();
        assertThat(candidateProfileRepository.findById(otherUserId)).isPresent();
    }

    @Test
    @DisplayName("DELETE /api/v1/learning/internal/{userId}/erasure rejects missing or invalid token with 403")
    void eraseUserLearningData_withInvalidToken_returns403() throws Exception {
        UUID targetUserId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/learning/internal/{userId}/erasure", targetUserId)
                        .header("X-Internal-Service-Token", "wrong-tok"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.statusCode", is(403)));
    }
}
