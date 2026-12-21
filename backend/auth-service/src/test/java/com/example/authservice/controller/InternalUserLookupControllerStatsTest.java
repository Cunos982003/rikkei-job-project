package com.example.authservice.controller;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalUserLookupControllerStatsTest {

    @Test
    void getUserStats_returnsRoleAndStatusCounts() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        when(userRepo.countUsersGroupByRole()).thenReturn(List.of(
                new Object[] { UserRole.CANDIDATE, 50L },
                new Object[] { UserRole.HR, 10L },
                new Object[] { UserRole.ADMIN, 1L }));
        when(userRepo.countUsersGroupByStatus()).thenReturn(List.of(
                new Object[] { UserStatus.ACTIVE, 59L },
                new Object[] { UserStatus.LOCKED, 2L }));

        User lockedUser = new User();
        lockedUser.setId(UUID.randomUUID());
        lockedUser.setEmail("locked@rikkei.vn");
        lockedUser.setFullName("Locked User");
        lockedUser.setRole(UserRole.CANDIDATE);
        lockedUser.setStatus(UserStatus.LOCKED);
        lockedUser.setLockedReason("Spam");
        lockedUser.setLockedAt(Instant.now());
        when(userRepo.findRecentLockedUsers(any(Pageable.class))).thenReturn(List.of(lockedUser));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new InternalUserLookupController(userRepo)).build();

        mockMvc.perform(get("/api/v1/auth/internal/users/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(61))
                .andExpect(jsonPath("$.data.byRole.CANDIDATE").value(50))
                .andExpect(jsonPath("$.data.byRole.HR").value(10))
                .andExpect(jsonPath("$.data.byRole.ADMIN").value(1))
                .andExpect(jsonPath("$.data.byStatus.ACTIVE").value(59))
                .andExpect(jsonPath("$.data.lockedCount").value(2))
                .andExpect(jsonPath("$.data.recentLockedUsers[0].email").value("locked@rikkei.vn"));
    }

    @Test
    void getUserCountsAndActiveUsersByRoles_filtersActiveUsers() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        when(userRepo.countActiveUsersGroupByRole()).thenReturn(List.of(
                new Object[] { UserRole.CANDIDATE, 40L },
                new Object[] { UserRole.HR, 8L }));
        UUID hrId = UUID.randomUUID();
        when(userRepo.findActiveUserIdAndRoleByRoles(any())).thenReturn(List.<Object[]>of(
                new Object[] { hrId, UserRole.HR }));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new InternalUserLookupController(userRepo)).build();

        mockMvc.perform(get("/api/v1/auth/internal/user-counts-by-roles").param("roles", "HR,CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(48))
                .andExpect(jsonPath("$.data.byRole.HR").value(8))
                .andExpect(jsonPath("$.data.byRole.CANDIDATE").value(40));

        mockMvc.perform(get("/api/v1/auth/internal/active-users-by-roles").param("roles", "HR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].userId").value(hrId.toString()))
                .andExpect(jsonPath("$.data[0].role").value("HR"));

        UUID hrPage2Id = UUID.randomUUID();
        when(userRepo.findActiveUserIdAndRoleByRoles(any(), any(Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                        List.<Object[]>of(new Object[] { hrPage2Id, UserRole.HR })));

        mockMvc.perform(get("/api/v1/auth/internal/active-users-by-roles")
                        .param("roles", "HR")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].userId").value(hrPage2Id.toString()))
                .andExpect(jsonPath("$.data[0].role").value("HR"));
    }

    @Test
    void issueMentorSession_rejectsMalformedEmailAndUnlocksExpiredTemporaryLock() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        InternalUserLookupController controller = new InternalUserLookupController(userRepo);
        JwtTokenProvider tokenProvider = new JwtTokenProvider(
                "test-only-signing-key-not-for-production-32bytes", 3600L);
        controller.setJwtTokenProvider(tokenProvider);

        User lockedMentor = new User(
                null,
                "mentor-temp@rikkei.vn",
                "Temp Locked Mentor",
                UserRole.MENTOR,
                Instant.now().minusSeconds(3600),
                Instant.now().minusSeconds(1200));
        lockedMentor.setId(UUID.randomUUID());
        lockedMentor.setStatus(UserStatus.LOCKED);
        lockedMentor.setLockedReason(null);
        lockedMentor.setLockedUntil(Instant.now().minusSeconds(60));
        when(userRepo.findByEmailIgnoreCase("mentor-temp@rikkei.vn")).thenReturn(Optional.of(lockedMentor));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"mentor-without-at\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/auth/internal/users/mentor-session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"mentor-temp@rikkei.vn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
        assertThat(lockedMentor.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(lockedMentor.getLockedUntil()).isNull();
    }
}

