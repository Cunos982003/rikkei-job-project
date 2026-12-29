package com.example.authservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.example.authservice.entity.SystemSetting;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.SystemSettingRepository;
import com.example.authservice.repository.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "app.internal-service-token=test-internal-post-secret")
class InternalServicePostAuthTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SystemSettingRepository systemSettingRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("AUTH-02: POST /internal/users/mentor-session accepts valid X-Internal-Service-Token")
    void mentorSession_acceptsValidInternalServiceToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .header("X-Internal-Service-Token", "test-internal-post-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ext-mentor@rikkei.vn\",\"fullName\":\"External Mentor\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.email", is("ext-mentor@rikkei.vn")))
                .andExpect(jsonPath("$.data.role", is("MENTOR")))
                .andExpect(jsonPath("$.data.accessToken", notNullValue()));
    }

    @Test
    @DisplayName("AUTH-02: POST /internal/users/{id}/lock accepts valid X-Internal-Service-Token and locks user")
    void lockUserInternal_acceptsValidInternalServiceToken() throws Exception {
        User target = new User();
        target.setEmail("violator@rikkei.vn");
        target.setFullName("Violator User");
        target.setRole(UserRole.CANDIDATE);
        target.setStatus(UserStatus.ACTIVE);
        target.setCreatedAt(Instant.now());
        target.setUpdatedAt(Instant.now());
        User saved = userRepository.save(target);

        mockMvc.perform(post("/api/v1/auth/internal/users/{id}/lock", saved.getId())
                        .header("X-Internal-Service-Token", "test-internal-post-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Vi phạm minh chứng nghiêm trọng\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("LOCKED")));

        User reloaded = userRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(reloaded.getLockedReason()).isEqualTo("Vi phạm minh chứng nghiêm trọng");
    }

    @Test
    @DisplayName("AUTH-02: Invalid X-Internal-Service-Token or disallowed POST endpoint returns 401")
    void internalPost_rejectsInvalidTokenAndDisallowedEndpoints() throws Exception {
        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .header("X-Internal-Service-Token", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ext-mentor@rikkei.vn\",\"fullName\":\"External Mentor\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/internal/hr-accounts")
                        .header("X-Internal-Service-Token", "test-internal-post-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"hr@co.vn\",\"fullName\":\"HR\",\"companyId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("AUTH-05: GET /internal/settings/{key} accepts valid X-Internal-Service-Token")
    void getSettingInternal_acceptsValidInternalServiceToken() throws Exception {
        systemSettingRepository.save(new SystemSetting(
                "profile.max_avatar_size_mb",
                "{\"value\":5}",
                "PROFILE",
                "Max avatar upload size"));

        mockMvc.perform(get("/api/v1/auth/internal/settings/profile.max_avatar_size_mb")
                        .header("X-Internal-Service-Token", "test-internal-post-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));

        mockMvc.perform(get("/api/v1/auth/internal/settings/profile.max_avatar_size_mb")
                        .header("X-Internal-Service-Token", "wrong-secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("AUTH-06: GET /internal/hr-accounts/{id} accepts valid X-Internal-Service-Token")
    void getHrAccountInternal_acceptsValidInternalServiceToken() throws Exception {
        UUID companyId = UUID.randomUUID();
        User hr = new User();
        hr.setEmail("hr-lookup@rikkei.vn");
        hr.setFullName("HR Lookup");
        hr.setRole(UserRole.HR);
        hr.setCompanyId(companyId);
        hr.setStatus(UserStatus.ACTIVE);
        hr.setCreatedAt(Instant.now());
        hr.setUpdatedAt(Instant.now());
        User savedHr = userRepository.save(hr);

        mockMvc.perform(get("/api/v1/auth/internal/hr-accounts/{id}", savedHr.getId())
                        .header("X-Internal-Service-Token", "test-internal-post-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id", is(savedHr.getId().toString())))
                .andExpect(jsonPath("$.data.companyId", is(companyId.toString())))
                .andExpect(jsonPath("$.data.status", is("ACTIVE")));

        mockMvc.perform(get("/api/v1/auth/internal/hr-accounts/{id}", savedHr.getId())
                        .header("X-Internal-Service-Token", "wrong-secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("P0: POST /internal/users/mentor-session rejects ADMIN and STAFF target accounts with 403")
    void mentorSession_rejectsAdminAndStaffAccounts() throws Exception {
        User admin = new User();
        admin.setEmail("admin-target@rikkei.vn");
        admin.setFullName("Admin Target");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        userRepository.save(admin);

        User staff = new User();
        staff.setEmail("staff-target@rikkei.vn");
        staff.setFullName("Staff Target");
        staff.setRole(UserRole.STAFF);
        staff.setStatus(UserStatus.ACTIVE);
        staff.setCreatedAt(Instant.now());
        staff.setUpdatedAt(Instant.now());
        userRepository.save(staff);

        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .header("X-Internal-Service-Token", "test-internal-post-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin-target@rikkei.vn\",\"fullName\":\"Admin Target\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .header("X-Internal-Service-Token", "test-internal-post-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"staff-target@rikkei.vn\",\"fullName\":\"Staff Target\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("P0: ROLE_STAFF Bearer session is forbidden from mentor-session, lock, and erasure endpoints")
    void internalSensitiveEndpoints_rejectStaffRole() throws Exception {
        UUID targetId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .with(user("staff-actor").roles("STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ext-mentor@rikkei.vn\",\"fullName\":\"Mentor\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/auth/internal/users/{id}/lock", targetId)
                        .with(user("staff-actor").roles("STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"unauthorized\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/auth/internal/{id}/erasure", targetId)
                        .with(user("staff-actor").roles("STAFF")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("P0: DELETE /internal/{userId}/erasure blocks deleting the last active ADMIN")
    void eraseUserAuthData_blocksLastActiveAdmin() throws Exception {
        User admin = new User();
        admin.setEmail("last-admin@rikkei.vn");
        admin.setFullName("Last Admin");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        User savedAdmin = userRepository.save(admin);

        mockMvc.perform(delete("/api/v1/auth/internal/{userId}/erasure", savedAdmin.getId())
                        .header("X-Internal-Service-Token", "test-internal-post-secret"))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findById(savedAdmin.getId())).isPresent();
    }
}
