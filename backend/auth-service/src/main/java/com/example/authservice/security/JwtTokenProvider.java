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

    private final SecretKey key;
    private final long expirationSeconds;

    public JwtTokenProvider(String secret, long expirationSeconds) {
        this(secret, expirationSeconds, null);
    }

    @Autowired
    public JwtTokenProvider(
        @Value("${app.jwt.secret:" + DEFAULT_DEV_SECRET + "}") String secret,
        @Value("${app.jwt.expiration-seconds:28800}") long expirationSeconds,
        Environment environment
    ) {
        String safeSecret = secret == null ? "" : secret.trim();
        if (environment != null && environment.matchesProfiles("prod")) {
            if (safeSecret.isBlank()
                    || DEFAULT_DEV_SECRET.equals(safeSecret)
                    || safeSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException(
                        "JWT_SECRET không hợp lệ cho môi trường production (bắt buộc tối thiểu 32 byte và không được dùng giá trị mặc định).");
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
    }

    public String generateToken(User user) {
        return generateToken(user, Instant.now());
    }

    public String generateToken(User user, Instant issuedAtOverride) {
        Instant iat = issuedAtOverride != null ? issuedAtOverride : Instant.now();
        Instant expiry = iat.plusSeconds(expirationSeconds);

        String role = user.getRole() == null ? "ROLE_CANDIDATE" : user.getRole().withPrefix();
        return Jwts.builder()
            .subject(user.getId().toString())
            .claim("userId", user.getId().toString())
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

    public boolean validateToken(String token) {
        try {
            Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token);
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
}

