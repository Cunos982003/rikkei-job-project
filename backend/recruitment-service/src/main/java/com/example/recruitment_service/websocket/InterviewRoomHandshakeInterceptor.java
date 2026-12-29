package com.example.recruitment_service.websocket;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.example.recruitment_service.security.InterviewRoomTokenService.RoomTokenPayload;

import io.jsonwebtoken.JwtException;

@Component
public class InterviewRoomHandshakeInterceptor implements HandshakeInterceptor {
    public static final String ATTR_SCHEDULE_ID = "scheduleId";
    public static final String ATTR_USER_ID = "userId";
    public static final String ATTR_ROLE_IN_ROOM = "roleInRoom";
    public static final String ATTR_DISPLAY_NAME = "displayName";
    private static final String WS_SUBPROTOCOL_NAME = "rikkei-meet";
    private static final String WS_TOKEN_PROTOCOL_PREFIX = "bearer.";

    private final InterviewRoomTokenService roomTokenService;
    private final InterviewScheduleRepository scheduleRepository;
    private JobServiceClient jobServiceClient;

    @Autowired(required = false)
    public void setJobServiceClient(JobServiceClient jobServiceClient) {
        this.jobServiceClient = jobServiceClient;
    }

    public InterviewRoomHandshakeInterceptor(InterviewRoomTokenService roomTokenService) {
        this(roomTokenService, null);
    }

    @Autowired
    public InterviewRoomHandshakeInterceptor(
            InterviewRoomTokenService roomTokenService,
            InterviewScheduleRepository scheduleRepository) {
        this.roomTokenService = roomTokenService;
        this.scheduleRepository = scheduleRepository;
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes) {
        String token = null;
        String matchedSubprotocol = null;
        HttpHeaders reqHeaders = request.getHeaders();
        List<String> protocolHeaders = reqHeaders != null ? reqHeaders.get("Sec-WebSocket-Protocol") : null;
        if (protocolHeaders != null) {
            for (String headerLine : protocolHeaders) {
                if (headerLine == null) continue;
                for (String rawPart : headerLine.split(",")) {
                    String part = rawPart.trim();
                    if (WS_SUBPROTOCOL_NAME.equals(part)) {
                        matchedSubprotocol = WS_SUBPROTOCOL_NAME;
                    } else if (part.startsWith(WS_TOKEN_PROTOCOL_PREFIX)
                            && part.length() > WS_TOKEN_PROTOCOL_PREFIX.length()) {
                        token = part.substring(WS_TOKEN_PROTOCOL_PREFIX.length()).trim();
                    }
                }
            }
        }
        if (!StringUtils.hasText(token)) {
            MultiValueMap<String, String> queryParams = UriComponentsBuilder
                    .fromUri(request.getURI())
                    .build()
                    .getQueryParams();
            token = queryParams.getFirst("token");
        }
        if (!StringUtils.hasText(token)) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        try {
            RoomTokenPayload payload = roomTokenService.parseRoomToken(token.trim());
            if (roomTokenService.isParticipantRevoked(payload.scheduleId(), payload.userId())) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            if (scheduleRepository != null) {
                var scheduleOpt = scheduleRepository.findWithDetailsById(payload.scheduleId())
                        .or(() -> scheduleRepository.findById(payload.scheduleId()));
                if (scheduleOpt.isPresent()) {
                    var schedule = scheduleOpt.get();
                    InterviewScheduleStatus status = schedule.getStatus();
                    if (status == InterviewScheduleStatus.DONE || status == InterviewScheduleStatus.CANCELLED) {
                        response.setStatusCode(HttpStatus.CONFLICT);
                        return false;
                    }
                    if (jobServiceClient != null
                            && schedule.getRound() != null
                            && schedule.getRound().getRecruitment() != null
                            && schedule.getRound().getRecruitment().getJob_id() != null) {
                        UUID jobId = schedule.getRound().getRecruitment().getJob_id();
                        JobServiceClient.JobDetails job =
                                JobServiceClient.getJobInternalFailOpen(jobServiceClient, jobId);
                        if (job != null
                                && ("CLOSED".equalsIgnoreCase(job.status())
                                || "EXPIRED".equalsIgnoreCase(job.status()))) {
                            response.setStatusCode(HttpStatus.CONFLICT);
                            return false;
                        }
                    }
                }
            }
            if (matchedSubprotocol != null && response.getHeaders() != null) {
                response.getHeaders().set("Sec-WebSocket-Protocol", matchedSubprotocol);
            }
            attributes.put(ATTR_SCHEDULE_ID, payload.scheduleId());
            attributes.put(ATTR_USER_ID, payload.userId());
            attributes.put(ATTR_ROLE_IN_ROOM, payload.roleInRoom());
            attributes.put(ATTR_DISPLAY_NAME, payload.displayName());
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception) {
        // No-op
    }
}
