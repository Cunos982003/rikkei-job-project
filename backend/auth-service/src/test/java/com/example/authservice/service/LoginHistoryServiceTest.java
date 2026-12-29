package com.example.authservice.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.example.authservice.entity.LoginHistory;
import com.example.authservice.entity.User;
import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

class LoginHistoryServiceTest {

    private LoginHistoryRepository loginHistoryRepository;
    private UserRepository userRepository;
    private LoginHistoryService loginHistoryService;

    @BeforeEach
    void setUp() {
        loginHistoryRepository = mock(LoginHistoryRepository.class);
        userRepository = mock(UserRepository.class);
        loginHistoryService = new LoginHistoryService(loginHistoryRepository, userRepository);
    }

    @Test
    void recordSuccess_persistsForwardedIpAndUserAgent() {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.2");
        req.addHeader("User-Agent", "Mozilla/5.0 Chrome/130.0");

        loginHistoryService.recordSuccess(userId, "TungVNtob@gmail.com", req);

        ArgumentCaptor<LoginHistory> captor = ArgumentCaptor.forClass(LoginHistory.class);
        verify(loginHistoryRepository).saveAndFlush(captor.capture());

        LoginHistory saved = captor.getValue();
        assertEquals(userId, saved.getUserId());
        assertEquals("tungvntob@gmail.com", saved.getEmail());
        assertEquals("203.0.113.10", saved.getIpAddress());
        assertEquals("Mozilla/5.0 Chrome/130.0", saved.getUserAgent());
        assertEquals("SUCCESS", saved.getStatus());
        assertNull(saved.getFailureReason());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void recordFailure_resolvesUserIdByEmailAndStoresReason() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("tungvntob@gmail.com");
        when(userRepository.findByEmailIgnoreCase("tungvntob@gmail.com")).thenReturn(Optional.of(user));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Real-IP", "198.51.100.7");
        req.addHeader("User-Agent", "Safari/17");

        loginHistoryService.recordFailure("tungvntob@gmail.com", "Invalid email or password", req);

        ArgumentCaptor<LoginHistory> captor = ArgumentCaptor.forClass(LoginHistory.class);
        verify(loginHistoryRepository).saveAndFlush(captor.capture());

        LoginHistory saved = captor.getValue();
        assertEquals(userId, saved.getUserId());
        assertEquals("198.51.100.7", saved.getIpAddress());
        assertEquals("FAILED", saved.getStatus());
        assertEquals("Invalid email or password", saved.getFailureReason());
    }

    @Test
    void recordSuccess_swallowsPersistenceExceptionsWithoutBreakingLogin() {
        when(loginHistoryRepository.saveAndFlush(any())).thenThrow(new RuntimeException("DB down"));
        assertDoesNotThrow(() -> loginHistoryService.recordSuccess(UUID.randomUUID(), "user@test.vn", null));
    }

    @Test
    void recordSuccess_ignoresSpoofedForwardedHeadersFromUntrustedPublicRemoteAddr() {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("198.51.100.42");
        req.addHeader("X-Forwarded-For", "1.2.3.4");
        req.addHeader("X-Real-IP", "5.6.7.8");

        loginHistoryService.recordSuccess(userId, "user@test.vn", req);

        ArgumentCaptor<LoginHistory> captor = ArgumentCaptor.forClass(LoginHistory.class);
        verify(loginHistoryRepository).saveAndFlush(captor.capture());
        assertEquals("198.51.100.42", captor.getValue().getIpAddress());
    }

    @Test
    void recordSuccess_walksXForwardedForRightToLeftAndIgnoresSpoofedLeftmostIp() {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("172.18.0.5");
        req.addHeader("X-Forwarded-For", "1.1.1.1, 203.0.113.45, 10.0.0.12");

        loginHistoryService.recordSuccess(userId, "user@test.vn", req);

        ArgumentCaptor<LoginHistory> captor = ArgumentCaptor.forClass(LoginHistory.class);
        verify(loginHistoryRepository).saveAndFlush(captor.capture());
        assertEquals("203.0.113.45", captor.getValue().getIpAddress());
    }
}
