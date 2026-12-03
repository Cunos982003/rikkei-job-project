package com.example.recruitment_service.integration;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import com.example.recruitment_service.exception.ApiException;

@Component
public class RikkeiMeetClient {
    private static final String CLIENT_NAME = "rikkei-meet-service";
    private static final String CREATE_ROOM_PATH = "/meet/rooms";
    private static final String INTERNAL_MODE = "internal";

    private final RestClient restClient;
    private final String serviceKey;
    private final UpstreamResilienceSupport resilience;
    private final String meetMode;

    @Autowired
    public RikkeiMeetClient(
            @Value("${app.integrations.meet-service-url:http://localhost:9000}") String baseUrl,
            @Value("${app.integrations.meet-service-key:}") String serviceKey,
            @Value("${app.integrations.meet-mode:internal}") String meetMode,
            UpstreamResilienceSupport resilience) {
        this(baseUrl, serviceKey, meetMode, UpstreamResilienceSupport.defaultRestClientBuilder(), resilience);
    }

    RikkeiMeetClient(String baseUrl, String serviceKey, RestClient.Builder builder) {
        this(baseUrl, serviceKey, "external", builder, new UpstreamResilienceSupport());
    }

    RikkeiMeetClient(
            String baseUrl,
            String serviceKey,
            RestClient.Builder builder,
            UpstreamResilienceSupport resilience) {
        this(baseUrl, serviceKey, "external", builder, resilience);
    }

    RikkeiMeetClient(
            String baseUrl,
            String serviceKey,
            String meetMode,
            RestClient.Builder builder,
            UpstreamResilienceSupport resilience) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.serviceKey = serviceKey;
        this.meetMode = StringUtils.hasText(meetMode) ? meetMode.trim().toLowerCase() : INTERNAL_MODE;
        this.resilience = resilience;
    }

    public boolean isInternalMode() {
        return INTERNAL_MODE.equals(meetMode);
    }

    public String buildInternalRoomPath(UUID scheduleId) {
        if (scheduleId == null) {
            throw new IllegalArgumentException("scheduleId is required for internal room path");
        }
        return "/interviews/room/" + scheduleId;
    }

    public String createRoom(String title, Instant startAt, Instant endAt) {
        Map<String, Object> body = Map.of(
                "title", title,
                "startAt", startAt.toString(),
                "endAt", endAt.toString());

        MeetRoomResponse response = resilience.execute(
                CLIENT_NAME,
                () -> {
                    var request = restClient.post()
                            .uri(CREATE_ROOM_PATH)
                            .contentType(MediaType.APPLICATION_JSON);
                    if (StringUtils.hasText(serviceKey)) {
                        request = request.header("X-Service-Key", serviceKey);
                    }
                    return request.body(body).retrieve().body(MeetRoomResponse.class);
                },
                () -> new ApiException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ phòng họp Rikkei Meet tạm thời gián đoạn, vui lòng thử lại sau",
                        "SERVICE_UNAVAILABLE"));

        if (response == null || !StringUtils.hasText(response.roomUrl())) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Rikkei Meet returned an invalid roomUrl",
                    "SERVICE_UNAVAILABLE");
        }
        return response.roomUrl();
    }

    public record MeetRoomResponse(String title, String roomUrl, String startAt, String endAt) {
    }
}
