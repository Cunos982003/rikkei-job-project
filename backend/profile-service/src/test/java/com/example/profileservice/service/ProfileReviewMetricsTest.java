package com.example.profileservice.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ProfileEditRepository;
import com.example.profileservice.repository.ProfileReviewRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProfileReviewMetricsTest {

    private VisibilityService createService(
            CandidateProfileRepository profileRepo,
            SimpleMeterRegistry registry) {
        return new VisibilityService(
                profileRepo,
                mock(ProfileReviewRepository.class),
                mock(ProfileEditRepository.class),
                mock(com.example.profileservice.client.AssessmentServiceClient.class),
                mock(ProfileQueryService.class),
                mock(ContactAccessService.class),
                registry);
    }

    @Test
    void approveRecordsCounterTimerAndLogOnce() {
        UUID profileId = UUID.randomUUID();
        UUID staffUserId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .userId(profileId)
                .visibility(Visibility.PENDING)
                .build();

        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        when(profileRepo.findByUserIdForUpdate(profileId)).thenReturn(Optional.of(profile));
        when(profileRepo.save(any(CandidateProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        VisibilityService service = createService(profileRepo, registry);

        Logger logger = (Logger) LoggerFactory.getLogger(VisibilityService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.approve(profileId, staffUserId);

            Counter approvedCounter = registry.find("profile_review_total")
                    .tag("result", "approved")
                    .counter();
            assertThat(approvedCounter).isNotNull();
            assertThat(approvedCounter.count()).isEqualTo(1.0);

            Timer timer = registry.find("profile_review_seconds")
                    .tag("result", "approved")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(1);

            List<ILoggingEvent> logs = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.INFO
                            && e.getFormattedMessage().contains("Profile reviewed"))
                    .toList();
            assertThat(logs).hasSize(1);
            assertThat(logs.get(0).getFormattedMessage())
                    .contains("staffUserId=" + staffUserId)
                    .contains("profileId=" + profileId);
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void rejectRecordsCounterTimerAndLogOnce() {
        UUID profileId = UUID.randomUUID();
        UUID staffUserId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .userId(profileId)
                .visibility(Visibility.PENDING)
                .build();

        CandidateProfileRepository profileRepo = mock(CandidateProfileRepository.class);
        when(profileRepo.findByUserIdForUpdate(profileId)).thenReturn(Optional.of(profile));
        when(profileRepo.save(any(CandidateProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        VisibilityService service = createService(profileRepo, registry);

        Logger logger = (Logger) LoggerFactory.getLogger(VisibilityService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.reject(profileId, staffUserId, "Thông tin chưa đầy đủ");

            Counter rejectedCounter = registry.find("profile_review_total")
                    .tag("result", "rejected")
                    .counter();
            assertThat(rejectedCounter).isNotNull();
            assertThat(rejectedCounter.count()).isEqualTo(1.0);

            Timer timer = registry.find("profile_review_seconds")
                    .tag("result", "rejected")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(1);

            List<ILoggingEvent> logs = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.INFO
                            && e.getFormattedMessage().contains("Profile reviewed"))
                    .toList();
            assertThat(logs).hasSize(1);
            assertThat(logs.get(0).getFormattedMessage())
                    .contains("staffUserId=" + staffUserId)
                    .contains("profileId=" + profileId);
        } finally {
            logger.detachAppender(appender);
        }
    }
}
