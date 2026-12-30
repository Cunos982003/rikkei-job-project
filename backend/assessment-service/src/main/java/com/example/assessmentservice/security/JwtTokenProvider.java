package com.example.assessmentservice.security;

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

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;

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
        @SuppressWarnings("unchecked")
        List<String> rolesList = claims.get("roles", List.class);
        List<SimpleGrantedAuthority> authorities;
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
        return new UsernamePasswordAuthenticationToken(claims.getSubject(), token, authorities);
    }

    public String getUserId(String token) {
        return getClaims(token).getSubject();
    }

    public String getEmail(String token) {
        return getClaims(token).get("email", String.class);
    }

    public String getFullName(String token) {
        Claims claims = getClaims(token);
        String fullName = claims.get("fullName", String.class);
        if (fullName == null || fullName.isBlank()) {
            fullName = claims.get("full_name", String.class);
        }
        if (fullName == null || fullName.isBlank()) {
            fullName = claims.get("name", String.class);
        }
        return fullName;
    }

    public List<String> getRoles(String token) {
        Claims claims = getClaims(token);
        @SuppressWarnings("unchecked")
        List<String> roles = claims.get("roles", List.class);
        if (roles != null && !roles.isEmpty()) {
            return roles;
        }
        String role = claims.get("role", String.class);
        return role != null && !role.isBlank() ? List.of(role) : List.of("ROLE_CANDIDATE");
    }
}
