package com.example.evidenceservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final SecretKey key;

    public JwtTokenProvider(
            @Value("${app.jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}") String secret
    ) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
    }

    public boolean validateToken(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (claims.getExpiration() == null) {
                return false;
            }
            String tokenUse = claims.get("tokenUse", String.class);
            if (tokenUse != null && !tokenUse.isBlank() && !"access".equalsIgnoreCase(tokenUse.trim())) {
                return false;
            }
            String tokenType = claims.get("type", String.class);
            if (tokenType != null && !tokenType.isBlank() && !"access".equalsIgnoreCase(tokenType.trim())) {
                return false;
            }
            Object mustChangeObj = claims.get("mustChangePassword");
            if ((mustChangeObj instanceof Boolean b && b)
                    || (mustChangeObj instanceof String s && Boolean.parseBoolean(s.trim()))) {
                return false;
            }
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    public Claims getClaims(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public Authentication getAuthentication(String token) {
        Claims claims = getClaims(token);
        List<String> roles = extractNormalizedRoles(claims);
        List<SimpleGrantedAuthority> authorities = roles.stream()
                .map(SimpleGrantedAuthority::new)
                .toList();
        return new UsernamePasswordAuthenticationToken(getUserId(claims), token, authorities);
    }

    public String getUserId(String token) {
        return getUserId(getClaims(token));
    }

    private String getUserId(Claims claims) {
        if (StringUtils.hasText(claims.getSubject())) {
            return claims.getSubject().trim();
        }
        String userId = claims.get("userId", String.class);
        return StringUtils.hasText(userId) ? userId.trim() : null;
    }

    public String getEmail(String token) {
        String email = getClaims(token).get("email", String.class);
        return StringUtils.hasText(email) ? email.trim() : null;
    }

    public String getCompanyId(String token) {
        Object raw = getClaims(token).get("companyId");
        if (raw == null) {
            raw = getClaims(token).get("company_id");
        }
        if (raw == null) {
            return null;
        }
        String val = raw.toString().trim();
        return val.isEmpty() ? null : val;
    }

    public List<String> getRoles(String token) {
        return extractNormalizedRoles(getClaims(token));
    }

    private List<String> extractNormalizedRoles(Claims claims) {
        Object rawRoles = claims.get("roles");
        if (rawRoles instanceof List<?> list && !list.isEmpty()) {
            List<String> normalized = list.stream()
                    .filter(r -> r != null && !r.toString().isBlank())
                    .map(r -> normalizeRole(r.toString()))
                    .toList();
            if (!normalized.isEmpty()) {
                return normalized;
            }
        }
        String role = claims.get("role", String.class);
        if (StringUtils.hasText(role)) {
            return List.of(normalizeRole(role));
        }
        return List.of("ROLE_CANDIDATE");
    }

    private String normalizeRole(String role) {
        String upper = role.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
    }
}
