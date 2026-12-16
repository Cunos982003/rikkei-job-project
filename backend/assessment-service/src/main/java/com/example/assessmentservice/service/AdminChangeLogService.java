package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.entity.ChangeLog;
import com.example.assessmentservice.repository.ChangeLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminChangeLogService {

    private final ChangeLogRepository changeLogRepository;
    private final AuthClient authClient;

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    @Transactional
    public ChangeLog logChange(String entity, UUID entityId, String field,
                               String oldValue, String newValue, UUID adminId) {
        String reason = String.format("Admin %s %s: %s -> %s",
                adminId, field, oldValue != null ? oldValue : "null", newValue != null ? newValue : "null");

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

        return changeLogRepository.save(log);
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

        return changeLogRepository.save(log);
    }

    public Page<ChangeLog> getChangeLogs(String entity, UUID entityId, UUID adminId,
                                         String adminNameFilter,
                                         OffsetDateTime from, OffsetDateTime to, Pageable pageable) {
        // If adminNameFilter is provided, we need to fetch all matching records first,
        // then enrich with admin names, then filter by name.
        // This is not ideal for large datasets but works for current use case.
        // For better performance, we could add a search endpoint to auth-service.

        // First, get the page without admin name filter
        Page<ChangeLog> page = changeLogRepository.findWithFilters(entity, entityId, adminId, from, to, pageable);

        // Enrich with admin names
        enrichWithAdminNames(page.getContent());

        // If adminNameFilter is provided, filter the results
        if (adminNameFilter != null && !adminNameFilter.trim().isEmpty()) {
            String filterLower = adminNameFilter.trim().toLowerCase();
            List<ChangeLog> filtered = page.getContent().stream()
                    .filter(log -> log.getAdminName() != null && log.getAdminName().toLowerCase().contains(filterLower))
                    .collect(Collectors.toList());
            return new PageImpl<>(filtered, pageable, filtered.size());
        }

        return page;
    }

    public Page<ChangeLog> getChangeLogsByEntity(String entity, UUID entityId, Pageable pageable) {
        Page<ChangeLog> page = changeLogRepository.findByEntityAndEntityId(entity, entityId, pageable);
        enrichWithAdminNames(page.getContent());
        return page;
    }

    private void enrichWithAdminNames(List<ChangeLog> logs) {
        if (logs.isEmpty()) {
            return;
        }

        // Collect unique admin IDs
        List<UUID> adminIds = logs.stream()
                .map(ChangeLog::getAdminId)
                .distinct()
                .toList();

        // Fetch admin names from auth-service
        Map<UUID, String> adminNameMap = fetchAdminNames(adminIds);

        // Set admin names on logs
        for (ChangeLog log : logs) {
            String adminName = adminNameMap.get(log.getAdminId());
            if (adminName != null) {
                log.setAdminName(adminName);
            }
        }
    }

    private Map<UUID, String> fetchAdminNames(List<UUID> adminIds) {
        if (adminIds.isEmpty() || internalServiceToken == null || internalServiceToken.isBlank()) {
            return Map.of();
        }

        return adminIds.parallelStream()
                .collect(Collectors.toMap(
                        id -> id,
                        id -> {
                            try {
                                AuthUserDto user = authClient.getUserById(id, internalServiceToken);
                                return user != null ? user.fullName() : "Unknown";
                            } catch (Exception e) {
                                log.warn("Failed to fetch admin name for ID: {}", id, e);
                                return "Unknown";
                            }
                        }
                ));
    }
}