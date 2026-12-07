package com.example.recruitment_service.websocket;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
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

    private final InterviewRoomTokenService roomTokenService;
    private final InterviewScheduleRepository scheduleRepository;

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
        MultiValueMap<String, String> queryParams = UriComponentsBuilder
                .fromUri(request.getURI())
                .build()
                .getQueryParams();
        String token = queryParams.getFirst("token");
        if (!StringUtils.hasText(token)) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        try {
            RoomTokenPayload payload = roomTokenService.parseRoomToken(token.trim());
            if (scheduleRepository != null) {
                var scheduleOpt = scheduleRepository.findById(payload.scheduleId());
                if (scheduleOpt.isPresent()) {
                    InterviewScheduleStatus status = scheduleOpt.get().getStatus();
                    if (status == InterviewScheduleStatus.DONE || status == InterviewScheduleStatus.CANCELLED) {
                        response.setStatusCode(HttpStatus.CONFLICT);
                        return false;
                    }
                }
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
