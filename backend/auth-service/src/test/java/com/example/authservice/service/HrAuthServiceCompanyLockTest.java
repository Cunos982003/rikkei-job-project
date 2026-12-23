package com.example.authservice.service;

import com.example.authservice.client.CompanyStatusClient;
import com.example.authservice.dto.LoginRequest;
import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.repository.PasswordResetTokenRepository;
import com.example.authservice.repository.UserRepository;
import com.example.authservice.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HrAuthServiceCompanyLockTest {

    @Test
    void login_rejectsHrWhenCompanyIsLockedEvenIfHrUserIsActive() {
        UserRepository userRepo = mock(UserRepository.class);
        PasswordResetTokenRepository resetRepo = mock(PasswordResetTokenRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        JwtTokenProvider jwtProvider = mock(JwtTokenProvider.class);
        EmailService emailService = mock(EmailService.class);
        CompanyStatusClient companyStatusClient = mock(CompanyStatusClient.class);

        HrAuthService hrAuthService = new HrAuthService(userRepo, resetRepo, encoder, jwtProvider, emailService);
        hrAuthService.setCompanyStatusClient(companyStatusClient);

        UUID hrId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        User hr = new User();
        hr.setId(hrId);
        hr.setEmail("vothuong07011998@gmail.com");
        hr.setFullName("Lê Tuyển Dụng");
        hr.setRole(UserRole.HR);
        hr.setCompanyId(companyId);
        hr.setStatus(UserStatus.ACTIVE);
        hr.setPasswordHash("hashed");

        when(userRepo.findByEmailIgnoreCase("vothuong07011998@gmail.com")).thenReturn(Optional.of(hr));
        when(userRepo.findByEmailForUpdate("vothuong07011998@gmail.com")).thenReturn(Optional.of(hr));
        when(encoder.matches("Pass123@", "hashed")).thenReturn(true);
        when(userRepo.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(companyStatusClient.isCompanyLocked(companyId)).thenReturn(true);

        SsoException ex = assertThrows(
                SsoException.class,
                () -> hrAuthService.login(new LoginRequest("vothuong07011998@gmail.com", "Pass123@")));

        assertEquals(ErrorCode.ACCOUNT_LOCKED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Doanh nghiệp của bạn đang bị khóa"));
        verifyNoInteractions(jwtProvider);
    }
}
