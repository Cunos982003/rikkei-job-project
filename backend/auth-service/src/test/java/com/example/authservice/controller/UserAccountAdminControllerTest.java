package com.example.authservice.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class UserAccountAdminControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private MockMvc mockMvc;
    private String adminToken;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        userRepository.deleteAll();

        User admin = new User();
        admin.setEmail("admin-page@rikkei.vn");
        admin.setFullName("Admin Page Test");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        admin = userRepository.save(admin);
        adminToken = jwtTokenProvider.generateToken(admin);

        User staff = new User();
        staff.setEmail("staff-page@rikkei.vn");
        staff.setFullName("Staff Page Test");
        staff.setRole(UserRole.STAFF);
        staff.setStatus(UserStatus.ACTIVE);
        staff.setCreatedAt(Instant.now());
        staff.setUpdatedAt(Instant.now());
        userRepository.save(staff);
    }

    @Test
    @DisplayName("AUTH-04: GET /api/v1/admin/users returns standardized PageData (items + pagination)")
    void listUsers_returnsStandardizedPageData() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andExpect(jsonPath("$.data.pagination.page", is(0)))
                .andExpect(jsonPath("$.data.pagination.size", is(10)))
                .andExpect(jsonPath("$.data.pagination.totalElements", is(2)))
                .andExpect(jsonPath("$.data.pagination.totalPages", is(1)))
                .andExpect(jsonPath("$.data.pagination.isFirst", is(true)))
                .andExpect(jsonPath("$.data.pagination.isLast", is(true)));
    }
}
