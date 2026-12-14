package com.example.authservice.controller;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
}

