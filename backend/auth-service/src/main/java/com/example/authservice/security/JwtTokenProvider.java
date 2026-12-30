package com.example.authservice.security;

import com.example.authservice.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);
    static final String DEFAULT_DEV_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    static final String CLAIM_TOKEN_USE = "tokenUse";
    static final String CLAIM_SESSION_ID = "sid";
    static final String TOKEN_USE_REFRESH = "refresh";
    static final long DEFAULT_REFRESH_EXPIRATION_SECONDS = 604_800L;

    private final SecretKey key;
    private final long expirationSeconds;
    private final long refreshExpirationSeconds;

    public JwtTokenProvider(String secret, long expirationSeconds) {
        this(secret, expirationSeconds, null, false);
    }

    public JwtTokenProvider(String secret, long expirationSeconds, Environment environment) {
        this(secret, expirationSeconds, environment, false);
    }

    @Autowired
    public JwtTokenProvider(
        @Value("${app.jwt.secret:" + DEFAULT_DEV_SECRET + "}") String secret,
        @Value("${app.jwt.expiration-seconds:28800}") long expirationSeconds,
        Environment environment,
        @Value("${app.jwt.enforce-strong-secret:false}") boolean enforceStrongSecret
    ) {
        this(secret, expirationSeconds, DEFAULT_REFRESH_EXPIRATION_SECONDS, environment, enforceStrongSecret);
    }

    public JwtTokenProvider(
        String secret,
        long expirationSeconds,
        long refreshExpirationSeconds,
        Environment environment,
        boolean enforceStrongSecret
    ) {
        String safeSecret = secret == null ? "" : secret.trim();
        if (environment != null && environment.matchesProfiles("prod")) {
            if (safeSecret.isBlank()) {
                throw new IllegalStateException(
                        "JWT_SECRET không được để trống trong môi trường production.");
            }
            boolean weakOrDefault = DEFAULT_DEV_SECRET.equals(safeSecret)
                    || safeSecret.getBytes(StandardCharsets.UTF_8).length < 32;
            if (weakOrDefault) {
                String msg = "JWT_SECRET đang dùng giá trị mặc định hoặc yếu (< 32 byte) trong môi trường production. "
                        + "Hãy tạo khóa mới bằng 'openssl rand -hex 32', đồng bộ cho toàn bộ services trong .env.prod rồi bật JWT_ENFORCE_STRONG_SECRET=true.";
                if (enforceStrongSecret) {
                    throw new IllegalStateException(msg);
                }
                log.error("[SECURITY CRITICAL] {}", msg);
            }
        }
        byte[] keyBytes = safeSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expirationSeconds = expirationSeconds;
        this.refreshExpirationSeconds = Math.max(60L, refreshExpirationSeconds);
    }

    public String generateToken(User user) {
        return generateToken(user, Instant.now());
    }

    public String generateToken(User user, Instant issuedAtOverride) {
        return generateToken(user, issuedAtOverride, UUID.randomUUID().toString());
    }

    public String generateToken(User user, Instant issuedAtOverride, String sessionId) {
        Instant iat = issuedAtOverride != null ? issuedAtOverride : Instant.now();
        Instant expiry = iat.plusSeconds(expirationSeconds);
        String resolvedSid = (sessionId != null && !sessionId.isBlank())
                ? sessionId.trim()
                : UUID.randomUUID().toString();

        String role = user.getRole() == null ? "ROLE_CANDIDATE" : user.getRole().withPrefix();
        return Jwts.builder()
            .subject(user.getId().toString())
            .claim("userId", user.getId().toString())
            .claim(CLAIM_SESSION_ID, resolvedSid)
            .claim("companyId", user.getCompanyId() != null ? user.getCompanyId().toString() : null)
            .claim("lmsUserId", user.getLmsUserId())
            .claim("email", user.getEmail())
            .claim("fullName", user.getFullName())
            .claim("role", role)
            .claim("roles", List.of(role))
            .claim("mustChangePassword", user.isMustChangePassword())
            .issuedAt(Date.from(iat))
            .expiration(Date.from(expiry))
            .signWith(key)
            .compact();
    }

    public String generateRefreshToken(UUID userId, Instant issuedAtOverride) {
        return generateRefreshToken(userId, issuedAtOverride, UUID.randomUUID().toString());
    }

    public String generateRefreshToken(UUID userId, Instant issuedAtOverride, String sessionId) {
        Instant iat = issuedAtOverride != null ? issuedAtOverride : Instant.now();
        Instant expiry = iat.plusSeconds(refreshExpirationSeconds);
        String resolvedSid = (sessionId != null && !sessionId.isBlank())
                ? sessionId.trim()
                : UUID.randomUUID().toString();

        return Jwts.builder()
            .id(UUID.randomUUID().toString())
            .subject(userId.toString())
            .claim("userId", userId.toString())
            .claim(CLAIM_SESSION_ID, resolvedSid)
            .claim(CLAIM_TOKEN_USE, TOKEN_USE_REFRESH)
            .issuedAt(Date.from(iat))
            .expiration(Date.from(expiry))
            .signWith(key)
            .compact();
    }

    public Claims parseRefreshClaims(String token) {
        Claims claims = getClaims(token);
        if (!TOKEN_USE_REFRESH.equals(claims.get(CLAIM_TOKEN_USE, String.class))) {
            throw new JwtException("Token is not a refresh token");
        }
        return claims;
    }

    public boolean validateToken(String token) {
        try {
            Claims claims = getClaims(token);
            if (claims.getExpiration() == null) {
                return false;
            }
            String tokenUse = claims.get(CLAIM_TOKEN_USE, String.class);
            if (tokenUse != null && !tokenUse.isBlank() && !"access".equalsIgnoreCase(tokenUse.trim())) {
                return false;
            }
            String tokenType = claims.get("type", String.class);
            if (tokenType != null && !tokenType.isBlank() && !"access".equalsIgnoreCase(tokenType.trim())) {
                return false;
            }
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    public Claims getClaims(String token) {
        return Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    public Authentication getAuthentication(String token) {
        Claims claims = getClaims(token);
        List<SimpleGrantedAuthority> authorities;
        @SuppressWarnings("unchecked")
        List<String> rolesList = claims.get("roles", List.class);
        if (rolesList != null && !rolesList.isEmpty()) {
            authorities = rolesList.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(SimpleGrantedAuthority::new)
                .toList();
        } else {
            String role = claims.get("role", String.class);
            if (role == null || role.isBlank()) {
                role = "ROLE_CANDIDATE";
            }
            authorities = List.of(new SimpleGrantedAuthority(role));
        }
        String principal = claims.getSubject();

        return new UsernamePasswordAuthenticationToken(principal, token, authorities);
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    public long getRefreshExpirationSeconds() {
        return refreshExpirationSeconds;
    }
}

