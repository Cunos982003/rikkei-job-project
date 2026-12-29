package com.example.ai_career_service.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final SecretKey key;

    public JwtTokenProvider(
            @Value("${app.jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}") String secret) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("app.jwt.secret must not be blank");
        }
        byte[] keyBytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
    }

    public boolean validateToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (claims.getExpiration() == null) {
                return false;
            }
            String tokenUse = claims.get("tokenUse", String.class);
            if (StringUtils.hasText(tokenUse) && !"access".equalsIgnoreCase(tokenUse.trim())) {
                return false;
            }
            String tokenType = claims.get("type", String.class);
            if (StringUtils.hasText(tokenType) && !"access".equalsIgnoreCase(tokenType.trim())) {
                return false;
            }
            Object mustChangeObj = claims.get("mustChangePassword");
            if (mustChangeObj instanceof Boolean b && b) {
                return false;
            }
            if (mustChangeObj instanceof String s && Boolean.parseBoolean(s.trim())) {
                return false;
            }
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT token in ai-career-service: {}", ex.getMessage());
            return false;
        }
    }

    public Authentication getAuthentication(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String principal = claims.get("userId", String.class);
        if (!StringUtils.hasText(principal)) {
            principal = claims.getSubject();
        }
        if (!StringUtils.hasText(principal)) {
            return null;
        }

        List<SimpleGrantedAuthority> authorities = extractAuthorities(claims);
        return new UsernamePasswordAuthenticationToken(principal.trim(), token, authorities);
    }

    private List<SimpleGrantedAuthority> extractAuthorities(Claims claims) {
        Object rolesObj = claims.get("roles");
        if (rolesObj instanceof Collection<?> rawRoles && !rawRoles.isEmpty()) {
            List<SimpleGrantedAuthority> list = rawRoles.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .map(this::normalizeAuthority)
                    .map(SimpleGrantedAuthority::new)
                    .toList();
            if (!list.isEmpty()) {
                return list;
            }
        }
        String singleRole = claims.get("role", String.class);
        if (!StringUtils.hasText(singleRole) && rolesObj instanceof String s) {
            singleRole = s;
        }
        if (StringUtils.hasText(singleRole)) {
            return List.of(new SimpleGrantedAuthority(normalizeAuthority(singleRole)));
        }
        return List.of();
    }

    private String normalizeAuthority(String raw) {
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
    }
}
