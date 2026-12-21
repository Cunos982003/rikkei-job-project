package com.example.authservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.authservice.client.lms.LmsClient;
import com.example.authservice.client.lms.LmsUserResponse;
import com.example.authservice.dto.AuthResponse;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.Mockito.when;

@SpringBootTest
class SsoServiceTransactionTest {

    @Autowired
    private SsoService ssoService;

    @MockitoBean
    private LmsClient lmsClient;

    @Test
    void authenticateWithTicket_doesNotOpenTransactionBeforeLmsVerifyTicket() {
        AtomicBoolean txActiveDuringLmsVerify = new AtomicBoolean(true);
        when(lmsClient.verifyTicket("tx-check-ticket-01")).thenAnswer(inv -> {
            txActiveDuringLmsVerify.set(TransactionSynchronizationManager.isActualTransactionActive());
            return new LmsUserResponse(
                    "lms-tx-01",
                    "tx01@rikkei.edu.vn",
                    "TX Check Student",
                    "CANDIDATE",
                    Instant.now().toString());
        });

        AuthResponse response = ssoService.authenticateWithTicket("tx-check-ticket-01");
        assertThat(response.accessToken()).isNotBlank();
        assertThat(txActiveDuringLmsVerify.get()).isFalse();
    }
}
