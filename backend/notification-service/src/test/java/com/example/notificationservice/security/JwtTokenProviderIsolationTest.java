package com.example.notificationservice.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderIsolationTest {

    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Test
    void validateToken_rejectsRoomStreamRefreshGrafanaMustChangePasswordAndMissingExp() {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, 3600L);
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();

        String roomToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("userId", UUID.randomUUID().toString())
                .claim("type", "INTERVIEW_ROOM")
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(roomToken)).isFalse();

        String streamToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("type", "INTERVIEW_RECORDING_STREAM")
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(streamToken)).isFalse();

        String refreshToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("tokenUse", "refresh")
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(refreshToken)).isFalse();

        String mustChangeToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("mustChangePassword", true)
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(mustChangeToken)).isFalse();

        String noExpToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(noExpToken)).isFalse();

        String validAccessToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", "CANDIDATE")
                .claim("mustChangePassword", false)
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();
        assertThat(provider.validateToken(validAccessToken)).isTrue();
    }
}
