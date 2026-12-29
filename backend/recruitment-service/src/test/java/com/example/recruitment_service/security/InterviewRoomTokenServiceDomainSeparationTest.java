package com.example.recruitment_service.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InterviewRoomTokenServiceDomainSeparationTest {

    private static final String SHARED_JWT_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Test
    void roomToken_isIsolatedFromPrimaryJwtSecretEvenWithoutExplicitRoomSecret() {
        InterviewRoomTokenService service = new InterviewRoomTokenService(
                SHARED_JWT_SECRET,
                "",
                Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC));

        UUID scheduleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String roomToken = service.issueRoomToken(scheduleId, userId, "HOST", "hr@rikkei.vn");
        String streamToken = service.issueRecordingStreamToken(scheduleId, UUID.randomUUID(), userId);

        assertThat(service.parseRoomToken(roomToken).userId()).isEqualTo(userId);
        assertThat(service.parseRecordingStreamToken(streamToken).userId()).isEqualTo(userId);

        SecretKey primaryJwtKey = Keys.hmacShaKeyFor(SHARED_JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> Jwts.parser().verifyWith(primaryJwtKey).build().parseSignedClaims(roomToken))
                .isInstanceOf(SignatureException.class);
        assertThatThrownBy(() -> Jwts.parser().verifyWith(primaryJwtKey).build().parseSignedClaims(streamToken))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    void roomToken_usesExplicitRoomSecretWhenConfigured() {
        String explicitSecret = "ExplicitRoomSecretKey_MustBeAtLeast32BytesLong_12345";
        InterviewRoomTokenService explicitService = new InterviewRoomTokenService(
                SHARED_JWT_SECRET,
                explicitSecret,
                Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC));
        InterviewRoomTokenService defaultService = new InterviewRoomTokenService(
                SHARED_JWT_SECRET,
                "",
                Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC));

        String token = explicitService.issueRoomToken(UUID.randomUUID(), UUID.randomUUID(), "GUEST", "Ung vien");

        assertThat(explicitService.parseRoomToken(token).displayName()).isEqualTo("Ung vien");
        assertThatThrownBy(() -> defaultService.parseRoomToken(token))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }
}
