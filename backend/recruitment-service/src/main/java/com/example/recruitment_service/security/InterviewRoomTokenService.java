package com.example.recruitment_service.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class InterviewRoomTokenService {
    public static final String TOKEN_TYPE = "INTERVIEW_ROOM";
    private static final Duration TOKEN_TTL = Duration.ofHours(4);

    private final SecretKey key;
    private final Clock clock;

    @Autowired
    public InterviewRoomTokenService(
            @Value("${app.jwt.secret}") String secret,
            Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.clock = clock;
    }

    public String issueRoomToken(
            UUID scheduleId,
            UUID userId,
            String roleInRoom,
            String displayName) {
        Instant now = Instant.now(clock);
        Instant exp = now.plus(TOKEN_TTL);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", TOKEN_TYPE)
                .claim("scheduleId", scheduleId.toString())
                .claim("userId", userId.toString())
                .claim("roleInRoom", roleInRoom)
                .claim("displayName", StringUtils.hasText(displayName) ? displayName : roleInRoom)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    public RoomTokenPayload parseRoomToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .clock(() -> Date.from(Instant.now(clock)))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String type = claims.get("type", String.class);
        if (!TOKEN_TYPE.equals(type)) {
            throw new IllegalArgumentException("Invalid interview room token type");
        }
        UUID scheduleId = UUID.fromString(claims.get("scheduleId", String.class));
        UUID userId = UUID.fromString(claims.get("userId", String.class));
        String roleInRoom = claims.get("roleInRoom", String.class);
        String displayName = claims.get("displayName", String.class);
        if (!StringUtils.hasText(roleInRoom)) {
            throw new IllegalArgumentException("Missing roleInRoom claim");
        }
        return new RoomTokenPayload(scheduleId, userId, roleInRoom, displayName);
    }

    public record RoomTokenPayload(
            UUID scheduleId,
            UUID userId,
            String roleInRoom,
            String displayName) {
    }
}
