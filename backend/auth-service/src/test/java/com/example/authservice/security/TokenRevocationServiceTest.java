package com.example.authservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class TokenRevocationServiceTest {

    private ObjectProvider<StringRedisTemplate> redisProvider;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private TokenRevocationService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redisProvider = mock(ObjectProvider.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new TokenRevocationService(redisProvider, 28800L);
    }

    @Test
    @DisplayName("AUTH-02/03: markRevokedBeforeNow rejects prior/same-second tokens with 7d TTL while replacement (revokedAt + 1) succeeds")
    void markRevokedBeforeNow_rejectsOldTokenAndAllowsReplacement() {
        UUID userId = UUID.randomUUID();
        long revokedAt = service.markRevokedBeforeNow(userId);

        verify(valueOps).set(
                eq("auth:revoked-before:" + userId),
                eq(String.valueOf(revokedAt)),
                eq(Duration.ofSeconds(604800L)));

        when(valueOps.multiGet(anyList())).thenReturn(Arrays.asList(null, String.valueOf(revokedAt)));

        // Old token issued at or before revokedAt -> rejected
        String oldResult = service.checkTokenRevocation(userId, Date.from(Instant.ofEpochSecond(revokedAt)));
        assertThat(oldResult).isNotNull();

        // Replacement token issued at revokedAt + 1 -> accepted
        String newResult = service.checkTokenRevocation(userId, Date.from(Instant.ofEpochSecond(revokedAt + 1)));
        assertThat(newResult).isNull();

        // nextValidIssuedAt computes >= revokedAt + 1
        when(valueOps.get("auth:revoked-before:" + userId)).thenReturn(String.valueOf(revokedAt));
        Instant nextIat = service.nextValidIssuedAt(userId);
        assertThat(nextIat.getEpochSecond()).isGreaterThanOrEqualTo(revokedAt + 1);
    }

    @Test
    @DisplayName("AUTH-02/03: markUserRevoked revokes session for 7d and clearUserRevoked removes Redis key")
    void markAndClearUserRevoked() {
        UUID userId = UUID.randomUUID();
        service.markUserRevoked(userId);
        verify(valueOps).set(eq("auth:revoked-user:" + userId), eq("1"), eq(Duration.ofSeconds(604800L)));

        when(valueOps.multiGet(anyList())).thenReturn(Arrays.asList("1", null));
        assertThat(service.checkTokenRevocation(userId, new Date())).isNotNull();

        service.clearUserRevoked(userId);
        verify(redisTemplate).delete("auth:revoked-user:" + userId);
    }

    @Test
    @DisplayName("AUTH-01: tryRevokeRefreshToken atomically consumes jti once and rejects replay")
    void tryRevokeRefreshToken_allowsFirstUseAndRejectsReplay() {
        String jti = UUID.randomUUID().toString();
        Date expiresAt = Date.from(Instant.now().plusSeconds(3600));
        when(valueOps.setIfAbsent(eq("auth:revoked-refresh:" + jti), eq("1"), any(Duration.class)))
                .thenReturn(Boolean.TRUE, Boolean.FALSE);

        assertThat(service.tryRevokeRefreshToken(jti, expiresAt)).isTrue();
        assertThat(service.tryRevokeRefreshToken(jti, expiresAt)).isFalse();
        assertThat(service.tryRevokeRefreshToken(" ", expiresAt)).isFalse();
    }

    @Test
    @DisplayName("AUTH-03: Redis failure degrades safely without throwing exceptions")
    void redisFailure_failsSafeWithoutThrowing() {
        UUID userId = UUID.randomUUID();
        when(valueOps.multiGet(anyList())).thenThrow(new RuntimeException("Redis down"));
        assertThat(service.checkTokenRevocation(userId, new Date())).isNull();
    }

    @Test
    @DisplayName("Session logout revokes only the logged-out sid and keeps other sessions valid")
    void revokeSession_onlyRejectsMatchingSid() {
        UUID userId = UUID.randomUUID();
        service.revokeSession("sid-device-1");
        verify(valueOps).set(eq("auth:revoked-session:sid-device-1"), eq("1"), eq(Duration.ofSeconds(604800L)));

        when(valueOps.multiGet(List.of("auth:revoked-user:" + userId, "auth:revoked-before:" + userId, "auth:revoked-session:sid-device-1")))
                .thenReturn(Arrays.asList(null, null, "1"));
        when(valueOps.multiGet(List.of("auth:revoked-user:" + userId, "auth:revoked-before:" + userId, "auth:revoked-session:sid-device-2")))
                .thenReturn(Arrays.asList(null, null, null));

        assertThat(service.checkTokenRevocation(userId, new Date(), "sid-device-1")).isNotNull();
        assertThat(service.checkTokenRevocation(userId, new Date(), "sid-device-2")).isNull();
    }

    @Test
    @DisplayName("M1-08: tryRevokeRefreshToken fails closed when Redis throws during refresh rotation")
    void tryRevokeRefreshToken_failsClosedWhenRedisErrors() {
        String jti = UUID.randomUUID().toString();
        Date expiresAt = Date.from(Instant.now().plusSeconds(3600));
        when(valueOps.setIfAbsent(eq("auth:revoked-refresh:" + jti), eq("1"), any(Duration.class)))
                .thenThrow(new RuntimeException("Redis timeout"));

        assertThat(service.tryRevokeRefreshToken(jti, expiresAt)).isFalse();
    }
}
