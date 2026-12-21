package com.example.learningservice.security;

import com.example.learningservice.exception.ForbiddenException;
import com.example.learningservice.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Component
public class UserContextHelper {

    private static final String DEFAULT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private final String jwtSecret;
    private final boolean allowHeaderFallback;

    public UserContextHelper() {
        this.jwtSecret = DEFAULT_SECRET;
        this.allowHeaderFallback = true;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public UserContextHelper(
            @Value("${app.jwt.secret:" + DEFAULT_SECRET + "}") String jwtSecret,
            @Value("${spring.profiles.active:}") String activeProfiles) {
        this.jwtSecret = (jwtSecret != null && !jwtSecret.isBlank()) ? jwtSecret : DEFAULT_SECRET;
        this.allowHeaderFallback = activeProfiles != null && activeProfiles.contains("test");
    }

    public UUID resolveCandidateUserId(String headerUserId, String headerUserRole, String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                Claims claims = parseJwtClaims(token);
                String primaryRole = extractPrimaryRole(claims);
                if (primaryRole == null || primaryRole.isBlank()) {
                    throw new ForbiddenException("Bạn không có quyền thực hiện thao tác này. Token thiếu vai trò hợp lệ.");
                }
                validateCandidateRole(primaryRole);
                String subject = claims.get("userId") != null
                        ? claims.get("userId").toString()
                        : claims.getSubject();
                if (subject == null || subject.isBlank()) {
                    throw new UnauthorizedException("Token không chứa thông tin định danh người dùng.");
                }
                return parseOrDeterministicUuid(subject.trim());
            } catch (ForbiddenException | UnauthorizedException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Lỗi giải mã JWT: {}", e.getMessage());
                throw new UnauthorizedException("Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
            }
        }

        if (allowHeaderFallback) {
            validateCandidateRole(headerUserRole);
            if (headerUserId != null && !headerUserId.isBlank()) {
                return parseOrDeterministicUuid(headerUserId.trim());
            }
        }

        throw new UnauthorizedException("Vui lòng đăng nhập để thực hiện thao tác này.");
    }

    private void validateCandidateRole(String role) {
        if (role != null && !role.isBlank()) {
            String normalized = role.trim().toUpperCase().replace("ROLE_", "");
            if (!"CANDIDATE".equals(normalized)) {
                throw new ForbiddenException("Bạn không có quyền thực hiện thao tác này. Chức năng chỉ dành cho Ứng viên (CANDIDATE).");
            }
        }
    }

    public void requireStaffOrAdmin(String headerUserId, String headerUserRole, String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                Claims claims = parseJwtClaims(token);
                Collection<String> roles = extractRoles(claims);
                if (roles.contains("STAFF") || roles.contains("ADMIN")) {
                    return;
                }
                throw new ForbiddenException("Bạn không có quyền thực hiện thao tác này. Chức năng chỉ dành cho Cán bộ (STAFF).");
            } catch (ForbiddenException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Lỗi giải mã JWT: {}", e.getMessage());
                throw new UnauthorizedException("Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
            }
        }

        if (allowHeaderFallback && headerUserRole != null && !headerUserRole.isBlank()) {
            String normalized = headerUserRole.trim().toUpperCase().replace("ROLE_", "");
            if ("STAFF".equals(normalized) || "ADMIN".equals(normalized)) {
                return;
            }
            throw new ForbiddenException("Bạn không có quyền thực hiện thao tác này. Chức năng chỉ dành cho Cán bộ (STAFF).");
        }

        throw new UnauthorizedException("Vui lòng đăng nhập với quyền Cán bộ để thực hiện thao tác này.");
    }

    public record ActorContext(UUID userId, String role, String email) {}

    public ActorContext resolveMentorOrStaffContext(String headerUserId, String headerUserRole, String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                Claims claims = parseJwtClaims(token);
                Collection<String> roles = extractRoles(claims);
                if (roles.isEmpty()) {
                    throw new ForbiddenException("Token thiếu thông tin vai trò.");
                }
                String normalized = roles.stream()
                        .filter(r -> "MENTOR".equals(r) || "STAFF".equals(r) || "ADMIN".equals(r))
                        .findFirst()
                        .orElseThrow(() -> new ForbiddenException("Bạn không có quyền xem lộ trình học tập của thực tập sinh."));
                String subject = claims.get("userId") != null ? claims.get("userId").toString() : claims.getSubject();
                if (subject == null || subject.isBlank()) {
                    throw new UnauthorizedException("Token không chứa thông tin định danh người dùng.");
                }
                String email = claims.get("email") != null ? claims.get("email").toString() : null;
                return new ActorContext(parseOrDeterministicUuid(subject.trim()), normalized, email);
            } catch (ForbiddenException | UnauthorizedException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Lỗi giải mã JWT: {}", e.getMessage());
                throw new UnauthorizedException("Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
            }
        }

        if (allowHeaderFallback && headerUserRole != null && !headerUserRole.isBlank()
                && headerUserId != null && !headerUserId.isBlank()) {
            String normalized = headerUserRole.trim().toUpperCase().replace("ROLE_", "");
            if ("MENTOR".equals(normalized) || "STAFF".equals(normalized) || "ADMIN".equals(normalized)) {
                return new ActorContext(parseOrDeterministicUuid(headerUserId.trim()), normalized, null);
            }
            throw new ForbiddenException("Bạn không có quyền xem lộ trình học tập của thực tập sinh.");
        }

        throw new UnauthorizedException("Vui lòng đăng nhập với quyền Mentor hoặc Cán bộ để thực hiện thao tác này.");
    }

    private UUID parseOrDeterministicUuid(String rawId) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(rawId.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String extractPrimaryRole(Claims claims) {
        Collection<String> roles = extractRoles(claims);
        return roles.isEmpty() ? null : roles.iterator().next();
    }

    private Collection<String> extractRoles(Claims claims) {
        java.util.LinkedHashSet<String> result = new java.util.LinkedHashSet<>();
        Object single = claims.get("role");
        if (single != null && !single.toString().isBlank()) {
            addNormalizedRoles(result, single.toString());
        }
        Object multi = claims.get("roles");
        if (multi instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null && !item.toString().isBlank()) {
                    addNormalizedRoles(result, item.toString());
                }
            }
        } else if (multi != null && !multi.toString().isBlank()) {
            addNormalizedRoles(result, multi.toString());
        }
        return result;
    }

    private void addNormalizedRoles(java.util.Set<String> target, String raw) {
        for (String part : raw.split(",")) {
            String norm = part.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
            if (!norm.isEmpty()) {
                target.add(norm);
            }
        }
    }

    private Claims parseJwtClaims(String token) {
        Claims claims;
        // Ưu tiên cách mã hóa UTF-8 bytes đồng bộ với auth-service
        try {
            SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
            claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (Exception e) {
            // Dự phòng giải mã qua HexFormat nếu token được ký bằng key Hex
            try {
                SecretKey hexKey = Keys.hmacShaKeyFor(HexFormat.of().parseHex(jwtSecret));
                claims = Jwts.parser()
                        .verifyWith(hexKey)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
            } catch (Exception ignored) {
                throw e;
            }
        }
        String tokenUse = claims.get("tokenUse", String.class);
        String type = claims.get("type", String.class);
        if ("refresh".equalsIgnoreCase(tokenUse)
                || "refresh".equalsIgnoreCase(type)
                || "grafana-sso".equalsIgnoreCase(tokenUse)
                || "grafana-sso".equalsIgnoreCase(type)) {
            throw new UnauthorizedException("Token không hợp lệ cho truy cập API.");
        }
        return claims;
    }
}
