package com.example.recruitment_service.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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
    public static final String RECORDING_STREAM_TOKEN_TYPE = "INTERVIEW_RECORDING_STREAM";
    private static final Duration TOKEN_TTL = Duration.ofHours(4);
    private static final Duration STREAM_TOKEN_TTL = Duration.ofMinutes(15);

    private final SecretKey key;
    private final Clock clock;
    private final ConcurrentHashMap<ParticipantKey, Instant> revokedParticipants = new ConcurrentHashMap<>();

    private record ParticipantKey(UUID scheduleId, UUID userId) {
    }

    public InterviewRoomTokenService(String secret, Clock clock) {
        this(secret, "", clock);
    }

    @Autowired
    public InterviewRoomTokenService(
            @Value("${app.jwt.secret}") String jwtSecret,
            @Value("${app.interview.room-jwt-secret:}") String roomSecret,
            Clock clock) {
        this.key = deriveRoomKey(jwtSecret, roomSecret);
        this.clock = clock;
    }

    private static SecretKey deriveRoomKey(String jwtSecret, String roomSecret) {
        try {
            if (StringUtils.hasText(roomSecret)) {
                byte[] explicitBytes = roomSecret.trim().getBytes(StandardCharsets.UTF_8);
                if (explicitBytes.length >= 32) {
                    return Keys.hmacShaKeyFor(explicitBytes);
                }
                return Keys.hmacShaKeyFor(java.security.MessageDigest.getInstance("SHA-256")
                        .digest(explicitBytes));
            }
            byte[] derived = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("rikkei-interview-room-v1:" + (jwtSecret == null ? "" : jwtSecret))
                            .getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(derived);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public void revokeParticipantToken(UUID scheduleId, UUID userId) {
        if (scheduleId == null || userId == null) {
            return;
        }
        Instant now = Instant.now(clock);
        pruneExpiredRevocations(now);
        revokedParticipants.put(new ParticipantKey(scheduleId, userId), now.plus(TOKEN_TTL));
    }

    public boolean isParticipantRevoked(UUID scheduleId, UUID userId) {
        if (scheduleId == null || userId == null) {
            return false;
        }
        ParticipantKey key = new ParticipantKey(scheduleId, userId);
        Instant expiresAt = revokedParticipants.get(key);
        if (expiresAt == null) {
            return false;
        }
        Instant now = Instant.now(clock);
        if (!expiresAt.isAfter(now)) {
            revokedParticipants.remove(key, expiresAt);
            return false;
        }
        return true;
    }

    public void clearParticipantRevocation(UUID scheduleId, UUID userId) {
        if (scheduleId == null || userId == null) {
            return;
        }
        revokedParticipants.remove(new ParticipantKey(scheduleId, userId));
    }

    public void clearScheduleRevocations(UUID scheduleId) {
        if (scheduleId == null) {
            return;
        }
        revokedParticipants.keySet().removeIf(k -> scheduleId.equals(k.scheduleId()));
    }

    private void pruneExpiredRevocations(Instant now) {
        revokedParticipants.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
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

    public String issueRecordingStreamToken(UUID scheduleId, UUID companyId, UUID userId) {
        Instant now = Instant.now(clock);
        Instant exp = now.plus(STREAM_TOKEN_TTL);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", RECORDING_STREAM_TOKEN_TYPE)
                .claim("scheduleId", scheduleId.toString())
                .claim("companyId", companyId.toString())
                .claim("userId", userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    public RecordingStreamTokenPayload parseRecordingStreamToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .clock(() -> Date.from(Instant.now(clock)))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String type = claims.get("type", String.class);
        if (!RECORDING_STREAM_TOKEN_TYPE.equals(type)) {
            throw new IllegalArgumentException("Invalid recording stream token type");
        }
        UUID scheduleId = UUID.fromString(claims.get("scheduleId", String.class));
        UUID companyId = UUID.fromString(claims.get("companyId", String.class));
        UUID userId = UUID.fromString(claims.get("userId", String.class));
        return new RecordingStreamTokenPayload(scheduleId, companyId, userId);
    }

    public record RecordingStreamTokenPayload(
            UUID scheduleId,
            UUID companyId,
            UUID userId) {
    }
}
