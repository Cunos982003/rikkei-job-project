package com.example.authservice.service;

import com.example.authservice.repository.LoginHistoryRepository;
import com.example.authservice.repository.PasswordResetTokenRepository;
import com.example.authservice.repository.UsedSsoTicketRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Scheduled batched cleanup for expired SSO tickets, password reset tokens, and old login histories.
 */
@Component
public class AuthDataCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AuthDataCleanupJob.class);
    private static final int BATCH_SIZE = 500;
    private static final int MAX_BATCHES_PER_TABLE = 200;

    private final UsedSsoTicketRepository usedSsoTicketRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final LoginHistoryRepository loginHistoryRepository;
    private final TransactionTemplate transactionTemplate;
    private final Duration ticketAndResetRetention;
    private final Duration loginHistoryRetention;

    public AuthDataCleanupJob(
            UsedSsoTicketRepository usedSsoTicketRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            LoginHistoryRepository loginHistoryRepository,
            PlatformTransactionManager transactionManager,
            @Value("${app.cleanup.ticket-retention-days:7}") long ticketRetentionDays,
            @Value("${app.cleanup.login-history-retention-days:90}") long loginHistoryRetentionDays) {
        this.usedSsoTicketRepository = usedSsoTicketRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.loginHistoryRepository = loginHistoryRepository;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.ticketAndResetRetention = Duration.ofDays(Math.max(1L, ticketRetentionDays));
        this.loginHistoryRetention = Duration.ofDays(Math.max(1L, loginHistoryRetentionDays));
    }

    @Scheduled(cron = "${app.cleanup.cron:0 15 3 * * *}")
    public void cleanupExpiredRecords() {
        Instant now = Instant.now();
        Instant tokenCutoff = now.minus(ticketAndResetRetention);
        Instant historyCutoff = now.minus(loginHistoryRetention);

        int deletedTickets = deleteInBatches(
                pageable -> usedSsoTicketRepository.findIdsByUsedAtBefore(tokenCutoff, pageable),
                ids -> {
                    usedSsoTicketRepository.deleteByIdIn(ids);
                    return ids.size();
                });

        int deletedResetTokens = deleteInBatches(
                pageable -> passwordResetTokenRepository.findExpiredOrUsedIdsBefore(tokenCutoff, pageable),
                ids -> {
                    passwordResetTokenRepository.deleteByIdIn(ids);
                    return ids.size();
                });

        int deletedHistories = deleteInBatches(
                pageable -> loginHistoryRepository.findIdsByCreatedAtBefore(historyCutoff, pageable),
                ids -> {
                    loginHistoryRepository.deleteByIdIn(ids);
                    return ids.size();
                });

        if (deletedTickets > 0 || deletedResetTokens > 0 || deletedHistories > 0) {
            log.info("Auth data cleanup finished: usedSsoTickets={}, passwordResetTokens={}, loginHistories={}",
                    deletedTickets, deletedResetTokens, deletedHistories);
        }
    }

    private <ID> int deleteInBatches(
            Function<Pageable, List<ID>> fetchIds,
            Function<List<ID>, Integer> deleteBatch) {
        int totalDeleted = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_TABLE; batch++) {
            Integer deleted = executeTx(() -> {
                List<ID> ids = fetchIds.apply(PageRequest.of(0, BATCH_SIZE));
                if (ids == null || ids.isEmpty()) {
                    return 0;
                }
                return deleteBatch.apply(ids);
            });
            int count = deleted != null ? deleted : 0;
            totalDeleted += count;
            if (count < BATCH_SIZE) {
                break;
            }
        }
        return totalDeleted;
    }

    private <T> T executeTx(java.util.function.Supplier<T> supplier) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> supplier.get());
        }
        return supplier.get();
    }
}
