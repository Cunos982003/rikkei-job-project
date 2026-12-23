package com.example.authservice.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.client.AuditLogClient;
import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.dto.AdminUserResponse;
import com.example.authservice.dto.AdminUserSummaryResponse;
import com.example.authservice.dto.CreateInternalUserRequest;
import com.example.authservice.dto.LoginHistoryItemResponse;
import com.example.authservice.entity.LoginHistory;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.UserRepository;

class UserAccountAdminServiceTest {

    private UserRepository userRepository;
    private LoginHistoryRepository loginHistoryRepository;
    private PasswordEncoder passwordEncoder;
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    private ObjectProvider<StringRedisTemplate> redisProvider;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private AuditLogClient auditLogClient;
    private UserAccountAdminService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        loginHistoryRepository = mock(LoginHistoryRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        mailSenderProvider = mock(ObjectProvider.class);
        redisProvider = mock(ObjectProvider.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        auditLogClient = mock(AuditLogClient.class);

        when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-pw");
        when(loginHistoryRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(any(), eq("SUCCESS")))
                .thenReturn(Optional.empty());

        service = new UserAccountAdminService(
                userRepository,
                loginHistoryRepository,
                passwordEncoder,
                mailSenderProvider,
                redisProvider,
                auditLogClient,
                "no-reply@rikkeijobs.test",
                28800L);
    }

    @Test
    void createInternalUser_createsStaffAndAuditsWithoutPassword() {
        UUID actorId = UUID.randomUUID();
        when(userRepository.existsByEmail("staff.new@rikkei.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        AdminUserResponse res = service.createInternalUser(
                new CreateInternalUserRequest("staff.new@rikkei.vn", "Nguyen Staff", UserRole.STAFF),
                actorId);

        assertEquals(UserRole.STAFF, res.role());
        assertEquals(UserStatus.ACTIVE, res.status());
        assertTrue(res.mustChangePassword());
        assertNotNull(res.temporaryPassword());
        verify(auditLogClient).recordAdminAction(
                eq(actorId),
                eq("USER_CREATED"),
                eq("USER_ACCOUNT"),
                eq(res.id()),
                argThat(detail -> !detail.toString().contains(res.temporaryPassword())));
    }

    @Test
    void lockUser_blocksSelfLock() {
        UUID adminId = UUID.randomUUID();
        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.lockUser(adminId, "test", adminId));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void lockAndUnlockUser_updatesRedisAndAudits() {
        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = new User();
        target.setId(targetId);
        target.setEmail("hr@company.vn");
        target.setFullName("HR User");
        target.setRole(UserRole.HR);
        target.setStatus(UserStatus.ACTIVE);
        target.setCreatedAt(Instant.now());
        target.setUpdatedAt(Instant.now());

        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse locked = service.lockUser(targetId, "Vi phạm quy chế", actorId);
        assertEquals(UserStatus.LOCKED, locked.status());
        assertEquals("Vi phạm quy chế", locked.lockedReason());
        verify(valueOps).set(eq("auth:revoked-user:" + targetId), eq("1"), any(java.time.Duration.class));
        verify(auditLogClient).recordAdminAction(eq(actorId), eq("USER_LOCKED"), eq("USER_ACCOUNT"), eq(targetId), any(Map.class));

        AdminUserResponse unlocked = service.unlockUser(targetId, actorId);
        assertEquals(UserStatus.ACTIVE, unlocked.status());
        assertNull(unlocked.lockedReason());
        verify(redisTemplate).delete("auth:revoked-user:" + targetId);
        verify(auditLogClient).recordAdminAction(eq(actorId), eq("USER_UNLOCKED"), eq("USER_ACCOUNT"), eq(targetId), any(Map.class));
    }

    @Test
    void changeRole_blocksSelfDemotionAndAuditsValidChange() {
        UUID adminId = UUID.randomUUID();
        ResponseStatusException selfEx = assertThrows(
                ResponseStatusException.class,
                () -> service.changeRole(adminId, UserRole.STAFF, "test", adminId));
        assertEquals(HttpStatus.BAD_REQUEST, selfEx.getStatusCode());

        UUID targetId = UUID.randomUUID();
        User target = new User();
        target.setId(targetId);
        target.setEmail("mentor@rikkei.vn");
        target.setFullName("Mentor User");
        target.setRole(UserRole.MENTOR);
        target.setStatus(UserStatus.ACTIVE);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse changed = service.changeRole(targetId, UserRole.STAFF, "Chuyển bộ phận", adminId);
        assertEquals(UserRole.STAFF, changed.role());
        verify(valueOps).set(eq("auth:revoked-before:" + targetId), anyString(), any(java.time.Duration.class));
        verify(auditLogClient).recordAdminAction(eq(actorIdOrNull(adminId)), eq("USER_ROLE_CHANGED"), eq("USER_ACCOUNT"), eq(targetId), any(Map.class));
    }

    @Test
    void changeRole_blocksNoOpSameRole() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = new User();
        target.setId(targetId);
        target.setEmail("staff@rikkei.vn");
        target.setRole(UserRole.STAFF);
        target.setStatus(UserStatus.ACTIVE);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.changeRole(targetId, UserRole.STAFF, "no change", adminId));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void getSummary_aggregatesRoleAndStatusCounts() {
        when(userRepository.countUsersGroupByRole()).thenReturn(List.of(
                new Object[]{UserRole.CANDIDATE, 10L},
                new Object[]{UserRole.ADMIN, 2L},
                new Object[]{UserRole.STAFF, 3L}
        ));
        when(userRepository.countUsersGroupByStatus()).thenReturn(List.of(
                new Object[]{UserStatus.ACTIVE, 13L},
                new Object[]{UserStatus.LOCKED, 2L}
        ));

        AdminUserSummaryResponse summary = service.getSummary();

        assertEquals(15L, summary.totalUsers());
        assertEquals(13L, summary.activeUsers());
        assertEquals(2L, summary.lockedUsers());
        assertEquals(10L, summary.byRole().get("CANDIDATE"));
        assertEquals(2L, summary.byRole().get("ADMIN"));
        assertEquals(3L, summary.byRole().get("STAFF"));
        assertEquals(0L, summary.byRole().get("HR"));
    }

    @Test
    void getLoginHistory_queriesByUserIdOrEmail() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("tungvntob@gmail.com");
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        LoginHistory lh = new LoginHistory(userId, "tungvntob@gmail.com", "10.0.0.1", "Chrome", "SUCCESS", null);
        lh.setId(UUID.randomUUID());
        when(loginHistoryRepository.findTop50ByUserIdOrEmailIgnoreCaseOrderByCreatedAtDesc(userId, "tungvntob@gmail.com"))
                .thenReturn(List.of(lh));

        List<LoginHistoryItemResponse> items = service.getLoginHistory(userId);
        assertEquals(1, items.size());
        assertEquals("SUCCESS", items.get(0).status());
        assertEquals("10.0.0.1", items.get(0).ipAddress());
    }

    @Test
    void lockUser_defersRedisSideEffectUntilAfterCommit() {
        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = new User();
        target.setId(targetId);
        target.setEmail("defer-lock@rikkei.vn");
        target.setFullName("Defer Lock");
        target.setRole(UserRole.HR);
        target.setStatus(UserStatus.ACTIVE);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            service.lockUser(targetId, "Violation", actorId);
            verify(valueOps, never()).set(eq("auth:revoked-user:" + targetId), anyString(), any(java.time.Duration.class));

            org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                    .forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);
            verify(valueOps).set(eq("auth:revoked-user:" + targetId), eq("1"), any(java.time.Duration.class));
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void lockAndChangeRole_locksActiveAdminsForUpdateWhenProtectingLastAdmin() {
        UUID actorId = UUID.randomUUID();
        UUID lastAdminId = UUID.randomUUID();
        User admin = new User();
        admin.setId(lastAdminId);
        admin.setEmail("last-admin@rikkei.vn");
        admin.setFullName("Last Admin");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);

        when(userRepository.findById(lastAdminId)).thenReturn(Optional.of(admin));
        when(userRepository.findActiveUsersByRoleForUpdate(UserRole.ADMIN, UserStatus.ACTIVE))
                .thenReturn(List.of(admin));

        ResponseStatusException lockEx = assertThrows(
                ResponseStatusException.class,
                () -> service.lockUser(lastAdminId, "Attempt lock", actorId));
        assertEquals(HttpStatus.BAD_REQUEST, lockEx.getStatusCode());

        ResponseStatusException roleEx = assertThrows(
                ResponseStatusException.class,
                () -> service.changeRole(lastAdminId, UserRole.STAFF, "Attempt demote", actorId));
        assertEquals(HttpStatus.BAD_REQUEST, roleEx.getStatusCode());

        verify(userRepository, times(2)).findActiveUsersByRoleForUpdate(UserRole.ADMIN, UserStatus.ACTIVE);
        verify(userRepository, never()).countByRoleAndStatus(UserRole.ADMIN, UserStatus.ACTIVE);
    }

    @Test
    void unlockUser_blocksHrBelongingToLockedCompany() {
        UUID actorId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        User hrUser = new User();
        hrUser.setId(hrId);
        hrUser.setEmail("hr-locked-co@rikkei.vn");
        hrUser.setFullName("HR Locked Co");
        hrUser.setRole(UserRole.HR);
        hrUser.setCompanyId(companyId);
        hrUser.setStatus(UserStatus.LOCKED);

        CompanyStatusClient companyStatusClient = mock(CompanyStatusClient.class);
        when(companyStatusClient.isCompanyLocked(companyId)).thenReturn(true);
        service.setCompanyStatusClient(companyStatusClient);
        when(userRepository.findById(hrId)).thenReturn(Optional.of(hrUser));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.unlockUser(hrId, actorId));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(userRepository, never()).save(any());
    }

    private UUID actorIdOrNull(UUID id) {
        return id;
    }
}
