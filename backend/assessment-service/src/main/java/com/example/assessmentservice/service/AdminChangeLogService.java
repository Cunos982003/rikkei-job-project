package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentAuditClient;
import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.entity.ChangeLog;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.ChangeLogRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminChangeLogService {

    private final ChangeLogRepository changeLogRepository;
    private final AuthClient authClient;
    private final EvaluationTemplateRepository evaluationTemplateRepository;
    private final SkillRepository skillRepository;

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    private AssessmentAuditClient assessmentAuditClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAssessmentAuditClient(AssessmentAuditClient assessmentAuditClient) {
        this.assessmentAuditClient = assessmentAuditClient;
    }

    @Transactional
    public ChangeLog logChange(String entity, UUID entityId, String field,
            String oldValue, String newValue, UUID adminId) {
        String reason = buildReadableReason(entity, field, oldValue, newValue);

        ChangeLog log = ChangeLog.builder()
                .entity(entity)
                .entityId(entityId)
                .field(field)
                .oldValue(oldValue)
                .newValue(newValue)
                .reason(reason)
                .adminId(adminId)
                .createdAt(OffsetDateTime.now())
                .build();

        ChangeLog saved = changeLogRepository.save(log);
        forwardToCentralAudit(saved);
        return saved;
    }

    private void forwardToCentralAudit(ChangeLog saved) {
        if (assessmentAuditClient == null || saved == null) {
            return;
        }
        String normalizedEntity = saved.getEntity() != null
                ? saved.getEntity().trim().replaceAll("[^A-Za-z0-9]+", "_").toUpperCase(Locale.ROOT)
                : "CONFIG";
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("entity", saved.getEntity());
        detail.put("field", saved.getField());
        detail.put("oldValue", saved.getOldValue());
        detail.put("newValue", saved.getNewValue());
        detail.put("summary", saved.getReason());
        assessmentAuditClient.recordEvent(
                saved.getAdminId() != null ? "ADMIN" : "SYSTEM",
                saved.getAdminId(),
                "ASSESSMENT_" + normalizedEntity + "_UPDATED",
                normalizedEntity,
                saved.getEntityId(),
                detail);
    }

    @Transactional
    public ChangeLog logChangeWithReason(String entity, UUID entityId, String field,
            String oldValue, String newValue, String reason, UUID adminId) {
        ChangeLog log = ChangeLog.builder()
                .entity(entity)
                .entityId(entityId)
                .field(field)
                .oldValue(oldValue)
                .newValue(newValue)
                .reason(reason)
                .adminId(adminId)
                .createdAt(OffsetDateTime.now())
                .build();

        ChangeLog saved = changeLogRepository.save(log);
        forwardToCentralAudit(saved);
        return saved;
    }

    public Page<ChangeLog> getChangeLogs(String entity, UUID entityId, UUID adminId,
            String adminNameFilter,
            OffsetDateTime from, OffsetDateTime to, Pageable pageable) {
        return getChangeLogs(entity, entityId, adminId, adminNameFilter, from, to, null, pageable);
    }

    public Page<ChangeLog> getChangeLogs(String entity, UUID entityId, UUID adminId,
            String adminNameFilter,
            OffsetDateTime from, OffsetDateTime to,
            String authorizationHeader, Pageable pageable) {
        Page<ChangeLog> page;
        if (adminNameFilter != null && !adminNameFilter.trim().isEmpty()) {
            String trimmedFilter = adminNameFilter.trim();
            List<UUID> matchedAdminIds;
            try {
                matchedAdminIds = authClient.searchUserIds(trimmedFilter, internalServiceToken, authorizationHeader);
            } catch (Exception ex) {
                log.warn("Failed to search admin users for change log filter: {}", ex.getMessage());
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Không thể lọc nhật ký theo tên quản trị viên lúc này do auth-service tạm thời không khả dụng");
            }
            if (matchedAdminIds == null || matchedAdminIds.isEmpty()) {
                return Page.empty(pageable);
            }
            if (adminId != null) {
                if (!matchedAdminIds.contains(adminId)) {
                    return Page.empty(pageable);
                }
                matchedAdminIds = List.of(adminId);
            }
            page = changeLogRepository.findWithFiltersAndAdminIds(entity, entityId, matchedAdminIds, from, to,
                    pageable);
        } else {
            page = changeLogRepository.findWithFilters(entity, entityId, adminId, from, to, pageable);
        }

        enrichChangeLogs(page.getContent(), authorizationHeader);
        return page;
    }

    public Page<ChangeLog> getChangeLogsByEntity(String entity, UUID entityId, Pageable pageable) {
        Page<ChangeLog> page = changeLogRepository.findByEntityAndEntityId(entity, entityId, pageable);
        enrichChangeLogs(page.getContent(), null);
        return page;
    }

    private void enrichChangeLogs(List<ChangeLog> logs, String authorizationHeader) {
        if (logs == null || logs.isEmpty()) {
            return;
        }
        enrichWithAdminUsers(logs, authorizationHeader);
        enrichWithEntityNames(logs);
    }

    private void enrichWithAdminUsers(List<ChangeLog> logs, String authorizationHeader) {
        List<UUID> adminIds = logs.stream()
                .map(ChangeLog::getAdminId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, AuthUserDto> adminMap = fetchAdminUsers(adminIds, authorizationHeader);

        for (ChangeLog entry : logs) {
            AuthUserDto user = adminMap.get(entry.getAdminId());
            if (user == null) {
                continue;
            }
            String displayName = (user.fullName() != null && !user.fullName().isBlank())
                    ? user.fullName().trim()
                    : user.email();
            if (displayName != null && !displayName.isBlank()) {
                entry.setAdminName(displayName);
            }
            if (user.email() != null && !user.email().isBlank()) {
                entry.setAdminEmail(user.email().trim());
            }
            if (user.role() != null && !user.role().isBlank()) {
                entry.setAdminRole(user.role().trim().toUpperCase(Locale.ROOT).replace("ROLE_", ""));
            }
        }
    }

    private void enrichWithEntityNames(List<ChangeLog> logs) {
        List<UUID> templateIds = logs.stream()
                .filter(l -> "TEMPLATE".equalsIgnoreCase(l.getEntity()) && l.getEntityId() != null)
                .map(ChangeLog::getEntityId)
                .distinct()
                .toList();

        Map<UUID, String> templateNames = new HashMap<>();
        if (!templateIds.isEmpty() && evaluationTemplateRepository != null) {
            for (EvaluationTemplate tpl : evaluationTemplateRepository.findAllById(templateIds)) {
                if (tpl.getId() != null && tpl.getName() != null) {
                    templateNames.put(tpl.getId(), tpl.getName());
                }
            }
        }

        List<UUID> skillIds = logs.stream()
                .filter(l -> "SKILL".equalsIgnoreCase(l.getEntity()) && l.getEntityId() != null)
                .map(ChangeLog::getEntityId)
                .distinct()
                .toList();

        Map<UUID, String> skillNames = new HashMap<>();
        if (!skillIds.isEmpty() && skillRepository != null) {
            for (Skill skill : skillRepository.findAllById(skillIds)) {
                if (skill.getId() != null && skill.getName() != null) {
                    String label = skill.getCode() != null && !skill.getCode().isBlank()
                            ? skill.getName() + " (" + skill.getCode() + ")"
                            : skill.getName();
                    skillNames.put(skill.getId(), label);
                }
            }
        }

        for (ChangeLog entry : logs) {
            if (entry.getEntity() == null) {
                continue;
            }
            String normalizedEntity = entry.getEntity().trim().toUpperCase(Locale.ROOT);
            switch (normalizedEntity) {
                case "TEMPLATE" -> entry.setEntityName(templateNames.get(entry.getEntityId()));
                case "SKILL" -> entry.setEntityName(skillNames.get(entry.getEntityId()));
                case "WEIGHT" -> entry.setEntityName(formatWeightSourceLabel(entry.getField()));
                default -> {
                    // Other entities are formatted on client side
                }
            }
        }
    }

    private Map<UUID, AuthUserDto> fetchAdminUsers(List<UUID> adminIds, String authorizationHeader) {
        boolean hasInternalToken = internalServiceToken != null && !internalServiceToken.isBlank();
        boolean hasAuthHeader = authorizationHeader != null && !authorizationHeader.isBlank();
        if (adminIds.isEmpty() || (!hasInternalToken && !hasAuthHeader)) {
            return Map.of();
        }

        Map<UUID, AuthUserDto> result = new HashMap<>();
        adminIds.parallelStream().forEach(id -> {
            try {
                AuthUserDto user = authClient.getUserById(id, internalServiceToken, authorizationHeader);
                if (user != null) {
                    synchronized (result) {
                        result.put(id, user);
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to fetch admin user info for ID: {}", id, e);
            }
        });
        return result;
    }

    private String buildReadableReason(String entity, String field, String oldValue, String newValue) {
        String normalizedEntity = entity == null ? "" : entity.trim().toUpperCase(Locale.ROOT);
        String normalizedField = field == null ? "" : field.trim().toLowerCase(Locale.ROOT);

        if ("TEMPLATE".equals(normalizedEntity)) {
            return switch (normalizedField) {
                case "create" -> "Tạo mới mẫu đánh giá";
                case "update" -> "Cập nhật thông tin mẫu đánh giá";
                case "delete" -> "Xóa mẫu đánh giá";
                case "toggle_active" -> "true".equalsIgnoreCase(newValue)
                        ? "Bật trạng thái hoạt động cho mẫu đánh giá"
                        : "Tạm tắt trạng thái hoạt động của mẫu đánh giá";
                case "add_criteria" -> "Thêm tiêu chí vào mẫu đánh giá";
                case "update_criteria" -> "Cập nhật tiêu chí đánh giá";
                case "delete_criteria" -> "Xóa tiêu chí khỏi mẫu đánh giá";
                default -> "Cập nhật mẫu đánh giá (" + field + ")";
            };
        }

        if ("SKILL".equals(normalizedEntity)) {
            return switch (normalizedField) {
                case "create" -> "Tạo mới kỹ năng trong danh mục";
                case "update" -> "Cập nhật thông tin kỹ năng";
                case "deactivate" -> "Vô hiệu hóa kỹ năng";
                case "delete" -> "Xóa kỹ năng khỏi danh mục";
                default -> "Cập nhật kỹ năng (" + field + ")";
            };
        }

        if ("WEIGHT".equals(normalizedEntity)) {
            String sourceLabel = formatWeightSourceLabel(field);
            return String.format("Điều chỉnh trọng số nguồn %s từ %s%% sang %s%%",
                    sourceLabel,
                    oldValue != null ? oldValue : "0",
                    newValue != null ? newValue : "0");
        }

        return String.format("Cập nhật %s (%s)", normalizedEntity.isEmpty() ? "dữ liệu" : normalizedEntity, field);
    }

    private String formatWeightSourceLabel(String source) {
        if (source == null) {
            return "Nguồn điểm";
        }
        return switch (source.trim().toUpperCase(Locale.ROOT)) {
            case "LMS" -> "Học tập LMS";
            case "EXAM" -> "Khảo thí / Bài thi";
            case "INTERNSHIP" -> "Thực tập IOC";
            case "MENTOR" -> "Đánh giá Mentor";
            default -> source;
        };
    }
}