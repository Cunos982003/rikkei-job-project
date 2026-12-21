package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.entity.ChangeLog;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.ChangeLogRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminChangeLogServiceTest {

    @Mock
    private ChangeLogRepository changeLogRepository;

    @Mock
    private AuthClient authClient;

    @Mock
    private EvaluationTemplateRepository evaluationTemplateRepository;

    @Mock
    private SkillRepository skillRepository;

    @InjectMocks
    private AdminChangeLogService changeLogService;

    @Test
    void logChangeGeneratesReadableVietnameseReasonForTemplateToggle() {
        UUID templateId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        when(changeLogRepository.save(any(ChangeLog.class))).thenAnswer(inv -> inv.getArgument(0));

        ChangeLog enabled = changeLogService.logChange("TEMPLATE", templateId, "toggle_active", "false", "true", actorId);
        ChangeLog disabled = changeLogService.logChange("TEMPLATE", templateId, "toggle_active", "true", "false", actorId);

        assertThat(enabled.getReason()).isEqualTo("Bật trạng thái hoạt động cho mẫu đánh giá");
        assertThat(disabled.getReason()).isEqualTo("Tạm tắt trạng thái hoạt động của mẫu đánh giá");
    }

    @Test
    void getChangeLogsEnrichesActorWithBearerAuthAndResolvesEntityNames() {
        UUID actorId = UUID.randomUUID();
        UUID templateId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();

        ChangeLog tplLog = ChangeLog.builder()
                .id(UUID.randomUUID())
                .entity("TEMPLATE")
                .entityId(templateId)
                .field("toggle_active")
                .oldValue("false")
                .newValue("true")
                .reason("Bật trạng thái hoạt động cho mẫu đánh giá")
                .adminId(actorId)
                .createdAt(OffsetDateTime.now())
                .build();

        ChangeLog skillLog = ChangeLog.builder()
                .id(UUID.randomUUID())
                .entity("SKILL")
                .entityId(skillId)
                .field("update")
                .oldValue("code=JAVA, name=Java, group=Backend")
                .newValue("code=JAVA, name=Java Core, group=Backend")
                .reason("Cập nhật thông tin kỹ năng")
                .adminId(actorId)
                .createdAt(OffsetDateTime.now())
                .build();

        PageRequest pageable = PageRequest.of(0, 20);
        when(changeLogRepository.findWithFilters(any(), any(), any(), any(), any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(tplLog, skillLog), pageable, 2));

        when(authClient.getUserById(eq(actorId), any(), eq("Bearer admin-jwt")))
                .thenReturn(new AuthUserDto(actorId, null, "admin@rikkei.edu.vn", "Nguyễn Quản Trị", "ROLE_ADMIN", null, false, "ACTIVE"));

        EvaluationTemplate template = EvaluationTemplate.builder()
                .id(templateId)
                .name("Java Backend – Thực tập")
                .build();
        when(evaluationTemplateRepository.findAllById(List.of(templateId))).thenReturn(List.of(template));

        Skill skill = Skill.builder()
                .id(skillId)
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .build();
        when(skillRepository.findAllById(List.of(skillId))).thenReturn(List.of(skill));

        Page<ChangeLog> result = changeLogService.getChangeLogs(
                null, null, null, null, null, null, "Bearer admin-jwt", pageable);

        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getContent().get(0).getAdminName()).isEqualTo("Nguyễn Quản Trị");
        assertThat(result.getContent().get(0).getAdminEmail()).isEqualTo("admin@rikkei.edu.vn");
        assertThat(result.getContent().get(0).getAdminRole()).isEqualTo("ADMIN");
        assertThat(result.getContent().get(0).getEntityName()).isEqualTo("Java Backend – Thực tập");
        assertThat(result.getContent().get(1).getEntityName()).isEqualTo("Java Core (JAVA)");
    }

    @Test
    void getChangeLogsLeavesAdminNameNullInsteadOfUnknownWhenAuthLookupFails() {
        UUID actorId = UUID.randomUUID();
        ChangeLog weightLog = ChangeLog.builder()
                .id(UUID.randomUUID())
                .entity("WEIGHT")
                .entityId(UUID.randomUUID())
                .field("INTERNSHIP")
                .oldValue("25")
                .newValue("30")
                .reason("Điều chỉnh trọng số")
                .adminId(actorId)
                .createdAt(OffsetDateTime.now())
                .build();

        PageRequest pageable = PageRequest.of(0, 20);
        when(changeLogRepository.findWithFilters(any(), any(), any(), any(), any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(weightLog), pageable, 1));
        when(authClient.getUserById(eq(actorId), any(), eq("Bearer admin-jwt")))
                .thenThrow(new RuntimeException("auth-service unavailable"));

        Page<ChangeLog> result = changeLogService.getChangeLogs(
                null, null, null, null, null, null, "Bearer admin-jwt", pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getAdminName()).isNull();
        assertThat(result.getContent().get(0).getEntityName()).isEqualTo("Thực tập IOC");
    }

    @Test
    void getChangeLogsFiltersByAdminNameInDatabasePagination() {
        UUID matchedAdminId = UUID.randomUUID();
        ChangeLog logEntry = ChangeLog.builder()
                .id(UUID.randomUUID())
                .entity("WEIGHT")
                .entityId(UUID.randomUUID())
                .field("LMS")
                .oldValue("25")
                .newValue("30")
                .reason("Điều chỉnh")
                .adminId(matchedAdminId)
                .createdAt(OffsetDateTime.now())
                .build();
        PageRequest pageable = PageRequest.of(0, 1);

        when(authClient.searchUserIds(eq("nguyen"), any(), eq("Bearer admin-jwt")))
                .thenReturn(List.of(matchedAdminId));
        when(changeLogRepository.findWithFiltersAndAdminIds(
                any(), any(), eq(List.of(matchedAdminId)), any(), any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(logEntry), pageable, 7));

        Page<ChangeLog> result = changeLogService.getChangeLogs(
                null, null, null, "  nguyen  ", null, null, "Bearer admin-jwt", pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getTotalElements()).isEqualTo(7L);
        assertThat(result.getTotalPages()).isEqualTo(7);

        when(authClient.searchUserIds(eq("khongtontai"), any(), eq("Bearer admin-jwt")))
                .thenReturn(List.of());
        Page<ChangeLog> empty = changeLogService.getChangeLogs(
                null, null, null, "khongtontai", null, null, "Bearer admin-jwt", pageable);
        assertThat(empty.getContent()).isEmpty();
        assertThat(empty.getTotalElements()).isEqualTo(0L);

        when(authClient.searchUserIds(eq("outage"), any(), eq("Bearer admin-jwt")))
                .thenThrow(new RuntimeException("auth down"));
        org.springframework.web.server.ResponseStatusException ex =
                org.junit.jupiter.api.Assertions.assertThrows(
                        org.springframework.web.server.ResponseStatusException.class,
                        () -> changeLogService.getChangeLogs(
                                null, null, null, "outage", null, null, "Bearer admin-jwt", pageable));
        assertThat(ex.getStatusCode().value()).isEqualTo(503);
    }
}
