package com.example.profileservice.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ContactAccessLog;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ContactAccessLogRepository;
import com.example.profileservice.repository.ContactRequestRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PiiUnlockMetricsTest {

    @Test
    void getContactIncrementsPiiUnlockTotalMatchesLogCountAndExcludesEmailPhone() {
        UUID companyId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();

        ContactRequestRepository requestRepo = mock(ContactRequestRepository.class);
        ContactAccessLogRepository logRepo = mock(ContactAccessLogRepository.class);
        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);

        when(requestRepo.countApprovedRequest(companyId, candidateId)).thenReturn(1L);
        CandidateProfile profile = CandidateProfile.builder()
                .userId(candidateId)
                .email("candidate.secret@example.com")
                .phone("0912345678")
                .build();
        when(profileRepo.findByUserId(candidateId)).thenReturn(Optional.of(profile));
        when(logRepo.save(any(ContactAccessLog.class))).thenAnswer(inv -> inv.getArgument(0));

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ContactAccessService service = new ContactAccessService(
                requestRepo, logRepo, profileRepo, restTemplate, registry);

        Logger logger = (Logger) LoggerFactory.getLogger(ContactAccessService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            ContactAccessService.ContactResponse response = service.getContact(companyId, hrId, candidateId);
            assertThat(response.getEmail()).isEqualTo("candidate.secret@example.com");
            assertThat(response.getPhone()).isEqualTo("0912345678");

            verify(logRepo, times(1)).save(any(ContactAccessLog.class));

            Counter counter = registry.find("pii_unlock_total").counter();
            assertThat(counter).isNotNull();
            assertThat(counter.count()).isEqualTo(1.0);

            List<ILoggingEvent> logs = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.INFO
                            && e.getFormattedMessage().contains("PII contact unlocked"))
                    .toList();
            assertThat(logs).hasSize(1);
            String msg = logs.get(0).getFormattedMessage();
            assertThat(msg)
                    .contains("actorId=" + hrId)
                    .contains("profileId=" + candidateId)
                    .doesNotContain("candidate.secret@example.com")
                    .doesNotContain("0912345678");
        } finally {
            logger.detachAppender(appender);
        }
    }
}
