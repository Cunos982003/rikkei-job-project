package com.example.recruitment_service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class RikkeiMeetClientTest {
    @Test
    void internalModeBuildsRelativeRoomPath() {
        RikkeiMeetClient client = new RikkeiMeetClient(
                "http://localhost:9000",
                "",
                "internal",
                RestClient.builder(),
                new UpstreamResilienceSupport());
        UUID scheduleId = UUID.randomUUID();

        assertThat(client.isInternalMode()).isTrue();
        assertThat(client.buildInternalRoomPath(scheduleId)).isEqualTo("/interviews/room/" + scheduleId);
    }

    @Test
    void externalModeDisablesInternalMode() {
        RikkeiMeetClient client = new RikkeiMeetClient(
                "http://localhost:9000",
                "",
                "external",
                RestClient.builder(),
                new UpstreamResilienceSupport());

        assertThat(client.isInternalMode()).isFalse();
    }

    @Test
    void buildInternalRoomPathRejectsNullScheduleId() {
        RikkeiMeetClient client = new RikkeiMeetClient(
                "http://localhost:9000",
                "",
                "internal",
                RestClient.builder(),
                new UpstreamResilienceSupport());

        assertThatThrownBy(() -> client.buildInternalRoomPath(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
