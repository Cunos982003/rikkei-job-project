package com.example.authservice.service;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.entity.SystemSetting;
import com.example.authservice.repository.SystemSettingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SystemSettingServiceTest {

    private SystemSettingRepository repository;
    private AuditLogClient auditLogClient;
    private SystemSettingService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(SystemSettingRepository.class);
        auditLogClient = mock(AuditLogClient.class);
        ObjectProvider<StringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        when(redisProvider.getIfAvailable()).thenReturn(null);
        service = new SystemSettingService(repository, redisProvider, auditLogClient, new ObjectMapper());
    }

    @Test
    void validatesContactRequestCooldownDaysBounds() {
        SystemSetting existing = new SystemSetting(
                "profile.contact_request_cooldown_days",
                "{\"value\":1}",
                "PROFILE",
                "Cooldown");
        when(repository.findById("profile.contact_request_cooldown_days")).thenReturn(Optional.of(existing));
        when(repository.save(any(SystemSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID actor = UUID.randomUUID();
        var updatedZero = service.updateSetting("profile.contact_request_cooldown_days", Map.of("value", 0), "Tắt cooldown", actor);
        assertThat(updatedZero.value()).containsEntry("value", 0);

        var updatedMax = service.updateSetting("profile.contact_request_cooldown_days", Map.of("value", 30), "Max 30 ngày", actor);
        assertThat(updatedMax.value()).containsEntry("value", 30);

        assertThatThrownBy(() -> service.updateSetting("profile.contact_request_cooldown_days", Map.of("value", -1), null, actor))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.updateSetting("profile.contact_request_cooldown_days", Map.of("value", 31), null, actor))
                .isInstanceOf(ResponseStatusException.class);
    }
}
