package com.example.authservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.authservice.entity.LoginHistory;
import com.example.authservice.entity.PasswordResetToken;
import com.example.authservice.entity.UsedSsoTicket;
import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.PasswordResetTokenRepository;
import com.example.authservice.repository.UsedSsoTicketRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class AuthDataCleanupJobTest {

    @Autowired
    private AuthDataCleanupJob cleanupJob;

    @Autowired
    private UsedSsoTicketRepository usedSsoTicketRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private LoginHistoryRepository loginHistoryRepository;

    @BeforeEach
    void cleanTables() {
        usedSsoTicketRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        loginHistoryRepository.deleteAll();
    }

    @Test
    void cleanupExpiredRecords_deletesOnlyStaleRecordsBeyondRetentionWindows() {
        Instant now = Instant.now();

        UsedSsoTicket staleTicket = usedSsoTicketRepository.save(
                new UsedSsoTicket("stale-ticket-1", now.minus(10, ChronoUnit.DAYS)));
        UsedSsoTicket freshTicket = usedSsoTicketRepository.save(
                new UsedSsoTicket("fresh-ticket-1", now.minus(2, ChronoUnit.DAYS)));

        PasswordResetToken expiredToken = passwordResetTokenRepository.save(
                new PasswordResetToken(UUID.randomUUID(), "hash-expired-1".repeat(4),
                        now.minus(9, ChronoUnit.DAYS), now.minus(10, ChronoUnit.DAYS)));
        PasswordResetToken activeToken = passwordResetTokenRepository.save(
                new PasswordResetToken(UUID.randomUUID(), "hash-active-01".repeat(4),
                        now.plus(30, ChronoUnit.MINUTES), now));

        LoginHistory staleHistory = new LoginHistory(
                UUID.randomUUID(), "old@rikkei.vn", "127.0.0.1", "Agent", "SUCCESS", null);
        staleHistory.setCreatedAt(now.minus(120, ChronoUnit.DAYS));
        staleHistory = loginHistoryRepository.save(staleHistory);

        LoginHistory recentHistory = new LoginHistory(
                UUID.randomUUID(), "new@rikkei.vn", "127.0.0.1", "Agent", "SUCCESS", null);
        recentHistory.setCreatedAt(now.minus(10, ChronoUnit.DAYS));
        recentHistory = loginHistoryRepository.save(recentHistory);

        cleanupJob.cleanupExpiredRecords();

        assertThat(usedSsoTicketRepository.findById(staleTicket.getId())).isEmpty();
        assertThat(usedSsoTicketRepository.findById(freshTicket.getId())).isPresent();

        assertThat(passwordResetTokenRepository.findById(expiredToken.getId())).isEmpty();
        assertThat(passwordResetTokenRepository.findById(activeToken.getId())).isPresent();

        assertThat(loginHistoryRepository.findById(staleHistory.getId())).isEmpty();
        assertThat(loginHistoryRepository.findById(recentHistory.getId())).isPresent();
    }
}
