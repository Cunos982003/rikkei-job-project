package com.example.authservice.service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.client.InAppNotificationClient;
import com.example.authservice.dto.SystemSettingDto;
import com.example.authservice.entity.SystemSetting;
import com.example.authservice.entity.UserRole;
import com.example.authservice.repository.SystemSettingRepository;
import com.example.authservice.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class SystemSettingService {
    private static final Logger log = LoggerFactory.getLogger(SystemSettingService.class);
    private static final String REDIS_SETTING_PREFIX = "system:settings:";
    private static final String MAINTENANCE_KEY = "system.maintenance_mode";

    private final SystemSettingRepository settingRepository;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final AuditLogClient auditLogClient;
    private final ObjectMapper objectMapper;
    private UserRepository userRepository;
    private InAppNotificationClient inAppNotificationClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setInAppNotificationClient(InAppNotificationClient inAppNotificationClient) {
        this.inAppNotificationClient = inAppNotificationClient;
    }

    public SystemSettingService(
            SystemSettingRepository settingRepository,
            ObjectProvider<StringRedisTemplate> redisProvider,
            AuditLogClient auditLogClient,
            ObjectMapper objectMapper) {
        this.settingRepository = settingRepository;
        this.redisProvider = redisProvider;
        this.auditLogClient = auditLogClient;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void syncSettingsOnStartup() {
        try {
            for (SystemSetting setting : settingRepository.findAll()) {
                syncSettingToRedis(setting.getSettingKey(), parseJsonMap(setting.getSettingValue()), setting.getSettingValue());
            }
        } catch (Exception ex) {
            log.warn("Skipped startup system_settings Redis sync: {}", ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<SystemSettingDto> listAllSettings() {
        return settingRepository.findAllByOrderByCategoryAscSettingKeyAsc().stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public SystemSettingDto getSettingByKey(String key) {
        SystemSetting setting = settingRepository.findById(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cấu hình: " + key));
        return toDto(setting);
    }

    @Transactional
    public SystemSettingDto updateSetting(
            String key,
            Map<String, Object> newValue,
            String reason,
            UUID actorId) {
        SystemSetting setting = settingRepository.findById(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cấu hình: " + key));

        validateSettingBounds(key, newValue);

        Map<String, Object> previousValue = parseJsonMap(setting.getSettingValue());
        String serialized;
        try {
            serialized = objectMapper.writeValueAsString(newValue);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá trị cấu hình JSON không hợp lệ");
        }

        setting.setSettingValue(serialized);
        setting.setUpdatedBy(actorId);
        setting.setUpdatedAt(Instant.now());
        SystemSetting saved = settingRepository.save(setting);

        AfterCommitSupport.runAfterCommit(() -> syncSettingToRedis(key, newValue, serialized));

        String action = MAINTENANCE_KEY.equals(key)
                ? "MAINTENANCE_MODE_CHANGED"
                : "feature.flags".equals(key)
                        ? "FEATURE_FLAG_TOGGLED"
                        : "SYSTEM_SETTING_UPDATED";

        Map<String, Object> detail = new LinkedHashMap<>();
        if (reason != null && !reason.isBlank()) {
            detail.put("reason", reason.trim());
        }
        detail.put("before", previousValue);
        detail.put("after", newValue);
        detail.put("metadata", Map.of("key", key, "category", saved.getCategory()));
        auditLogClient.recordAdminAction(actorId, action, "SYSTEM_SETTING", null, detail);

        if (MAINTENANCE_KEY.equals(key) && userRepository != null && inAppNotificationClient != null) {
            boolean enabled = Boolean.TRUE.equals(newValue.get("enabled"));
            String title = enabled
                    ? "Chế độ bảo trì hệ thống đã được BẬT"
                    : "Chế độ bảo trì hệ thống đã được TẮT";
            String body = "Quản trị viên vừa " + (enabled ? "bật" : "tắt")
                    + " chế độ bảo trì hệ thống (system.maintenance_mode)."
                    + (reason != null && !reason.isBlank() ? " Lý do: " + reason.trim() : "");
            try {
                List<UUID> adminIds = userRepository.findUserIdsByRoles(java.util.Set.of(UserRole.ADMIN));
                if (adminIds != null && !adminIds.isEmpty()) {
                    AfterCommitSupport.runAfterCommit(() -> {
                        for (UUID adminId : adminIds) {
                            if (adminId == null || adminId.equals(actorId)) continue;
                            inAppNotificationClient.sendNotificationAsync(
                                    adminId,
                                    "ADMIN",
                                    "SYSTEM_ANNOUNCEMENT",
                                    title,
                                    body,
                                    "/admin/settings",
                                    Map.of("kind", "MAINTENANCE_MODE_CHANGED", "enabled", String.valueOf(enabled)),
                                    null);
                        }
                    });
                }
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo bật/tắt bảo trì tới Admin: {}", ex.getMessage());
            }
        }

        return toDto(saved);
    }

    private void syncSettingToRedis(String key, Map<String, Object> valueMap, String serialized) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return;
        try {
            if (MAINTENANCE_KEY.equals(key)) {
                boolean enabled = Boolean.TRUE.equals(valueMap.get("enabled"));
                redis.opsForValue().set(REDIS_SETTING_PREFIX + MAINTENANCE_KEY, String.valueOf(enabled));
            } else {
                redis.opsForValue().set(REDIS_SETTING_PREFIX + key, serialized);
            }
        } catch (Exception ex) {
            log.warn("Could not sync setting {} to Redis: {}", key, ex.getMessage());
        }
    }

    private SystemSettingDto toDto(SystemSetting entity) {
        return new SystemSettingDto(
                entity.getSettingKey(),
                parseJsonMap(entity.getSettingValue()),
                entity.getCategory(),
                entity.getDescription(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt());
    }

    private void validateSettingBounds(String key, Map<String, Object> newValue) {
        if ("profile.contact_request_cooldown_days".equals(key)) {
            int days = parseIntegerSettingValue(
                    newValue,
                    "Thiếu trường 'value' cho thời gian chờ gửi lại yêu cầu mở liên hệ",
                    "Thời gian chờ gửi lại yêu cầu mở liên hệ phải là số nguyên (0 – 30 ngày)");
            if (days < 0 || days > 30) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Thời gian chờ gửi lại yêu cầu mở liên hệ phải nằm trong khoảng 0 – 30 ngày");
            }
            return;
        }
        if (!"profile.max_certificate_size_mb".equals(key) && !"profile.max_avatar_size_mb".equals(key)) {
            return;
        }
        int mb = parseIntegerSettingValue(
                newValue,
                "Thiếu trường 'value' cho cấu hình dung lượng tệp",
                "Giới hạn dung lượng phải là số nguyên (1 – 10 MB)");
        if (mb < 1 || mb > 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giới hạn dung lượng tải lên phải nằm trong khoảng 1 – 10 MB");
        }
    }

    private int parseIntegerSettingValue(Map<String, Object> newValue, String missingMsg, String invalidMsg) {
        Object raw = newValue != null ? newValue.get("value") : null;
        if (raw instanceof Number num) {
            return num.intValue();
        }
        if (raw instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalidMsg);
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, missingMsg);
    }

    private Map<String, Object> parseJsonMap(String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            return Map.of("raw", raw);
        }
    }
}
