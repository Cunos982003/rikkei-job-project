package com.example.profileservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * M2-05: Quản lý và xác thực quyền sở hữu tệp đã tải lên trong profile-service,
 * ngăn người dùng khác gắn tham chiếu /api/v1/files/... của nạn nhân vào hồ sơ/chứng chỉ/CV của mình.
 */
@Service
public class FileOwnershipService {

    private static final Logger log = LoggerFactory.getLogger(FileOwnershipService.class);

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public FileOwnershipService(@Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void recordUploadedFile(
            UUID uploaderId,
            String storagePath,
            String originalFilename,
            String contentType,
            long sizeBytes,
            String purpose) {
        if (jdbcTemplate == null || uploaderId == null || !StringUtils.hasText(storagePath)) {
            return;
        }
        String safeName = StringUtils.hasText(originalFilename) ? originalFilename.trim() : storagePath.trim();
        if (safeName.length() > 255) {
            safeName = safeName.substring(safeName.length() - 255);
        }
        String safeContentType = normalizeAllowedContentType(contentType);
        String safePurpose = normalizeAllowedPurpose(purpose);
        long safeSize = Math.max(1L, sizeBytes);
        try {
            jdbcTemplate.update(
                    "INSERT INTO files (user_id, filename, content_type, size_bytes, storage_path, purpose) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    uploaderId, safeName, safeContentType, safeSize, storagePath.trim(), safePurpose);
        } catch (Exception ex) {
            log.debug("Could not persist file ownership metadata for {}: {}", storagePath, ex.getMessage());
        }
    }

    public void assertCanReferenceFileUrl(UUID actorUserId, String rawUrl) {
        if (actorUserId == null || !StringUtils.hasText(rawUrl)) {
            return;
        }
        String storedName = extractInternalStoredName(rawUrl);
        if (storedName == null) {
            return;
        }
        if (storedName.startsWith("cvs/") || storedName.startsWith("minio/cvs/")) {
            throw new AccessDeniedException("Không được phép gắn đường dẫn CV PDF nội bộ vào tài nguyên này");
        }
        if (jdbcTemplate == null) {
            return;
        }

        List<UUID> uploaderOwners = findUploadedOwnersByStoredName(storedName);
        if (uploaderOwners != null && !uploaderOwners.isEmpty()
                && uploaderOwners.stream().noneMatch(actorUserId::equals)) {
            throw new AccessDeniedException("Bạn không có quyền sử dụng tệp do người dùng khác tải lên");
        }

        Set<UUID> existingAssetOwners = findBoundAssetOwnersByStoredName(storedName);
        for (UUID owner : existingAssetOwners) {
            if (owner != null && !owner.equals(actorUserId)) {
                throw new AccessDeniedException("Tệp này đang được gắn với hồ sơ của người dùng khác");
            }
        }
    }

    public List<UUID> findUploadedOwnersByStoredName(String storedName) {
        if (jdbcTemplate == null || !StringUtils.hasText(storedName)) {
            return List.of();
        }
        UrlMatchParams p = buildMatchParams(storedName);
        return queryOwnerIdsQuietly(
                "SELECT user_id FROM files WHERE storage_path = ? OR storage_path = ? OR storage_path LIKE ? ESCAPE '\\'",
                p);
    }

    public boolean isStillReferencedAfterErasure(String rawUrl) {
        if (jdbcTemplate == null || !StringUtils.hasText(rawUrl)) {
            return false;
        }
        String storedName = extractInternalStoredName(rawUrl);
        if (storedName == null) {
            return false;
        }
        List<UUID> uploadOwners = findUploadedOwnersByStoredName(storedName);
        if (uploadOwners != null && !uploadOwners.isEmpty()) {
            return true;
        }
        return !findBoundAssetOwnersByStoredName(storedName).isEmpty();
    }

    public static String extractInternalStoredName(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        String candidate = rawUrl.trim();
        if (candidate.startsWith("http://") || candidate.startsWith("https://")) {
            try {
                candidate = URI.create(candidate).getPath();
            } catch (Exception ex) {
                return null;
            }
            if (!StringUtils.hasText(candidate)) {
                return null;
            }
        }
        int queryIdx = candidate.indexOf('?');
        if (queryIdx >= 0) {
            candidate = candidate.substring(0, queryIdx);
        }
        int fragmentIdx = candidate.indexOf('#');
        if (fragmentIdx >= 0) {
            candidate = candidate.substring(0, fragmentIdx);
        }
        String normalized = null;
        int apiFilesIdx = candidate.indexOf("/api/v1/files/");
        if (apiFilesIdx >= 0) {
            normalized = candidate.substring(apiFilesIdx + "/api/v1/files/".length());
        } else if (candidate.startsWith("/files/")) {
            normalized = candidate.substring("/files/".length());
        } else if (candidate.startsWith("api/v1/files/")) {
            normalized = candidate.substring("api/v1/files/".length());
        }
        if (!StringUtils.hasText(normalized)) {
            return null;
        }
        normalized = normalized.trim();
        if (normalized.contains("..")) {
            throw new IllegalArgumentException("Đường dẫn tệp không hợp lệ");
        }
        if (normalized.startsWith("minio/") && !normalized.startsWith("minio/cvs/")) {
            normalized = normalized.substring("minio/".length());
        }
        return normalized;
    }

    private Set<UUID> findBoundAssetOwnersByStoredName(String storedName) {
        Set<UUID> owners = new HashSet<>();
        UrlMatchParams p = buildMatchParams(storedName);
        addOwnersQuietly(owners,
                "SELECT user_id FROM certificates WHERE file_url = ? OR file_url = ? OR file_url LIKE ? ESCAPE '\\'", p);
        addOwnersQuietly(owners,
                "SELECT user_id FROM candidate_profiles WHERE avatar_url = ? OR avatar_url = ? OR avatar_url LIKE ? ESCAPE '\\'", p);
        addOwnersQuietly(owners,
                "SELECT p.user_id FROM portfolio_media m JOIN portfolio_projects p ON m.project_id = p.id "
                        + "WHERE m.url = ? OR m.url = ? OR m.url LIKE ? ESCAPE '\\'", p);
        return owners;
    }

    private void addOwnersQuietly(Set<UUID> target, String sql, UrlMatchParams p) {
        List<UUID> found = queryOwnerIdsQuietly(sql, p);
        if (found != null) {
            target.addAll(found);
        }
    }

    private List<UUID> queryOwnerIdsQuietly(String sql, UrlMatchParams p) {
        try {
            List<UUID> ids = jdbcTemplate.queryForList(sql, UUID.class, p.localUrl, p.minioUrl, p.suffixPattern);
            return ids != null ? ids : List.of();
        } catch (Exception ex) {
            return new ArrayList<>();
        }
    }

    private record UrlMatchParams(String localUrl, String minioUrl, String suffixPattern) {}

    private static UrlMatchParams buildMatchParams(String storedName) {
        return new UrlMatchParams(
                "/api/v1/files/" + storedName,
                "/api/v1/files/minio/" + storedName,
                "%/" + escapeSqlLike(storedName));
    }

    private static String escapeSqlLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private static String normalizeAllowedContentType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return "application/pdf";
        }
        String lower = contentType.trim().toLowerCase(Locale.ROOT);
        if ("application/pdf".equals(lower) || "image/jpeg".equals(lower) || "image/png".equals(lower)) {
            return lower;
        }
        if ("image/jpg".equals(lower)) {
            return "image/jpeg";
        }
        return "application/pdf";
    }

    private static String normalizeAllowedPurpose(String purpose) {
        if (!StringUtils.hasText(purpose)) {
            return "CERTIFICATE";
        }
        String upper = purpose.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "CERTIFICATE", "EVIDENCE", "AVATAR" -> upper;
            default -> "CERTIFICATE";
        };
    }
}
