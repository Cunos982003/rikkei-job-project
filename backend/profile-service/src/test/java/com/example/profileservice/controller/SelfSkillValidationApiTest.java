package com.example.profileservice.controller;

import com.example.profileservice.common.exception.GlobalExceptionHandler;
import com.example.profileservice.service.CVService;
import com.example.profileservice.service.DataSyncService;
import com.example.profileservice.service.MentorEvaluationService;
import com.example.profileservice.service.MinioFileUploadService;
import com.example.profileservice.service.PortfolioService;
import com.example.profileservice.service.ProfileCommandService;
import com.example.profileservice.service.SkillProfileService;
import com.example.profileservice.service.VisibilityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.validation.beanvalidation.MethodValidationInterceptor;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SelfSkillValidationApiTest {

    private MockMvc mockMvc;
    private SkillProfileService skillProfileService;

    @BeforeEach
    void setUp() {
        skillProfileService = mock(SkillProfileService.class);
        ProfileController target = new ProfileController(
                mock(ProfileCommandService.class),
                skillProfileService,
                mock(VisibilityService.class),
                mock(PortfolioService.class),
                mock(CVService.class),
                mock(MinioFileUploadService.class),
                mock(DataSyncService.class),
                mock(MentorEvaluationService.class));

        LocalValidatorFactoryBean validatorFactory = new LocalValidatorFactoryBean();
        validatorFactory.afterPropertiesSet();

        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.addAdvice(new MethodValidationInterceptor(validatorFactory.getValidator()));
        ProfileController validatedProxy = (ProfileController) proxyFactory.getProxy();

        mockMvc = MockMvcBuilders.standaloneSetup(validatedProxy)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validatorFactory)
                .build();
    }

    @Test
    void returns400WhenSelfScoreExceeds100() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();

        mockMvc.perform(put("/api/v1/profiles/me/self-skills")
                        .header("X-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"skillId\":\"" + skillId + "\",\"selfScore\":999}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.message").value("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100"));

        verify(skillProfileService, never()).upsertSelfSkills(any(UUID.class), any());
    }

    @Test
    void returns400WhenSelfScoreIsNegative() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();

        mockMvc.perform(put("/api/v1/profiles/me/self-skills")
                        .header("X-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"skillId\":\"" + skillId + "\",\"selfScore\":-1}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.message").value("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100"));

        verify(skillProfileService, never()).upsertSelfSkills(any(UUID.class), any());
    }

    @Test
    void acceptsBoundaryScores0And100() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID skillId1 = UUID.randomUUID();
        UUID skillId2 = UUID.randomUUID();

        mockMvc.perform(put("/api/v1/profiles/me/self-skills")
                        .header("X-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"skillId\":\"" + skillId1 + "\",\"selfScore\":0},{\"skillId\":\"" + skillId2 + "\",\"selfScore\":100}]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(skillProfileService).upsertSelfSkills(eq(userId), any());
    }
}
