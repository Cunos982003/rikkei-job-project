package com.example.recruitment_service.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;

import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

class InterviewRoomSignalingHandlerTest {
    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-02T09:00:00Z");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private InterviewRoomSignalingHandler handler;
    private InterviewRoomTokenService tokenService;

    @BeforeEach
    void setUp() {
        handler = new InterviewRoomSignalingHandler();
        tokenService = new InterviewRoomTokenService(SECRET, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void handshakeInterceptor_rejectsMissingOrInvalidTokenAndAcceptsValidToken() {
        InterviewRoomHandshakeInterceptor interceptor = new InterviewRoomHandshakeInterceptor(tokenService);
        UUID scheduleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String token = tokenService.issueRoomToken(scheduleId, userId, "HOST", "hr@rikkei.vn");

        ServerHttpRequest badReq = mock(ServerHttpRequest.class);
        ServerHttpResponse badRes = mock(ServerHttpResponse.class);
        when(badReq.getURI()).thenReturn(URI.create("http://localhost:8086/ws/interviews"));
        assertThat(interceptor.beforeHandshake(badReq, badRes, mock(WebSocketHandler.class), new HashMap<>()))
                .isFalse();
        verify(badRes).setStatusCode(HttpStatus.UNAUTHORIZED);

        ServerHttpRequest goodReq = mock(ServerHttpRequest.class);
        ServerHttpResponse goodRes = mock(ServerHttpResponse.class);
        Map<String, Object> attrs = new HashMap<>();
        when(goodReq.getURI()).thenReturn(URI.create("http://localhost:8086/ws/interviews?token=" + token));
        assertThat(interceptor.beforeHandshake(goodReq, goodRes, mock(WebSocketHandler.class), attrs))
                .isTrue();
        assertThat(attrs.get(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID)).isEqualTo(scheduleId);
        assertThat(attrs.get(InterviewRoomHandshakeInterceptor.ATTR_ROLE_IN_ROOM)).isEqualTo("HOST");

        // Subprotocol header auth without putting roomToken in URL query string
        ServerHttpRequest headerReq = mock(ServerHttpRequest.class);
        ServerHttpResponse headerRes = mock(ServerHttpResponse.class);
        org.springframework.http.HttpHeaders reqHeaders = new org.springframework.http.HttpHeaders();
        reqHeaders.add("Sec-WebSocket-Protocol", "rikkei-meet, bearer." + token);
        org.springframework.http.HttpHeaders resHeaders = new org.springframework.http.HttpHeaders();
        when(headerReq.getURI()).thenReturn(URI.create("http://localhost:8086/ws/interviews"));
        when(headerReq.getHeaders()).thenReturn(reqHeaders);
        when(headerRes.getHeaders()).thenReturn(resHeaders);
        Map<String, Object> headerAttrs = new HashMap<>();
        assertThat(interceptor.beforeHandshake(headerReq, headerRes, mock(WebSocketHandler.class), headerAttrs))
                .isTrue();
        assertThat(headerAttrs.get(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID)).isEqualTo(scheduleId);
        assertThat(resHeaders.getFirst("Sec-WebSocket-Protocol")).isEqualTo("rikkei-meet");
    }

    @Test
    void waitingRoomFlow_admitsMultipleCandidatesBlocksPrematureSignalingAndSupportsMoveAndReject()
            throws Exception {
        UUID scheduleId = UUID.randomUUID();
        WebSocketSession hostSession = mockSession("host-1", scheduleId, UUID.randomUUID(), "HOST", "HR Lead");
        WebSocketSession cand1Session = mockSession("cand-1", scheduleId, UUID.randomUUID(), "PARTICIPANT", "Ung vien 1");
        WebSocketSession cand2Session = mockSession("cand-2", scheduleId, UUID.randomUUID(), "PARTICIPANT", "Ung vien 2");

        handler.afterConnectionEstablished(hostSession);
        handler.afterConnectionEstablished(cand1Session);
        handler.afterConnectionEstablished(cand2Session);

        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(2);

        // Waiting candidate cannot send OFFER before being admitted
        handler.handleTextMessage(cand1Session, textMsg(Map.of(
                "type", "OFFER",
                "targetPeerId", "host-1",
                "sdp", Map.of("type", "offer", "sdp", "fake"))));
        List<Map<String, Object>> hostMsgsBeforeAdmit = sentMessages(hostSession);
        assertThat(hostMsgsBeforeAdmit).noneMatch(m -> "OFFER".equals(m.get("type")));

        // Host admits cand-1
        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "ADMIT_PARTICIPANT",
                "targetPeerId", "cand-1")));
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(2);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(cand1Session)).anyMatch(m -> "ADMITTED".equals(m.get("type")));

        // Admitted cand-1 can relay OFFER and CHAT_MESSAGE
        handler.handleTextMessage(cand1Session, textMsg(Map.of(
                "type", "OFFER",
                "targetPeerId", "host-1",
                "sdp", Map.of("type", "offer", "sdp", "v=0"))));
        assertThat(sentMessages(hostSession)).anyMatch(m ->
                "OFFER".equals(m.get("type")) && "cand-1".equals(m.get("fromPeerId")));

        handler.handleTextMessage(cand1Session, textMsg(Map.of(
                "type", "CHAT_MESSAGE",
                "content", "Xin chao HR")));
        assertThat(sentMessages(hostSession)).anyMatch(m ->
                "CHAT_MESSAGE".equals(m.get("type")) && "Xin chao HR".equals(m.get("content")));
        assertThat(sentMessages(cand2Session)).noneMatch(m -> "CHAT_MESSAGE".equals(m.get("type")));

        // Host moves cand-1 back to waiting room
        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "MOVE_TO_WAITING",
                "targetPeerId", "cand-1")));
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(2);
        assertThat(sentMessages(cand1Session)).anyMatch(m -> "MOVED_TO_WAITING".equals(m.get("type")));

        // Host rejects cand-2
        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "REJECT_PARTICIPANT",
                "targetPeerId", "cand-2",
                "reason", "Đã chọn ứng viên khác")));
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(cand2Session)).anyMatch(m -> "REJECTED".equals(m.get("type")));
        verify(cand2Session).close(CloseStatus.NORMAL);
        verify(hostSession, never()).close(any());
    }

    @Test
    void rejoiningCandidate_requiresWaitingRoomApprovalAgain() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        UUID hostUserId = UUID.randomUUID();
        UUID candUserId = UUID.randomUUID();

        WebSocketSession hostSession = mockSession("host-1", scheduleId, hostUserId, "HOST", "HR Lead");
        WebSocketSession candFirst = mockSession("cand-1", scheduleId, candUserId, "PARTICIPANT", "Ứng viên A");

        handler.afterConnectionEstablished(hostSession);
        handler.afterConnectionEstablished(candFirst);

        // Host admits candidate the first time
        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "ADMIT_PARTICIPANT",
                "targetPeerId", "cand-1")));
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(2);

        // Candidate leaves the room
        handler.afterConnectionClosed(candFirst, CloseStatus.NORMAL);
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);

        // Candidate rejoins: must go to waiting room, NOT auto-admit
        WebSocketSession candSecond = mockSession("cand-2", scheduleId, candUserId, "PARTICIPANT", "Ứng viên A");
        handler.afterConnectionEstablished(candSecond);

        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(candSecond)).anyMatch(m ->
                "ROOM_STATE".equals(m.get("type")) && "WAITING".equals(m.get("status")));
    }

    @Test
    void secondHost_isRejectedWhenHostAlreadyInRoom() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        UUID hostUserId = UUID.randomUUID();

        WebSocketSession firstHost = mockSession("host-1", scheduleId, hostUserId, "HOST", "HR 1");
        WebSocketSession secondHost = mockSession("host-2", scheduleId, hostUserId, "HOST", "HR 2");

        handler.afterConnectionEstablished(firstHost);
        handler.afterConnectionEstablished(secondHost);

        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(secondHost)).anyMatch(m -> "HOST_ALREADY_IN_ROOM".equals(m.get("type")));
        verify(secondHost).close(any(CloseStatus.class));
        verify(firstHost, never()).close(any());
    }

    @Test
    void startingScreenShare_preemptsPreviousPresenterGoogleMeetStyle() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        WebSocketSession hostSession = mockSession("host-peer", scheduleId, UUID.randomUUID(), "HOST", "hr1@rikkeijobs.test");
        WebSocketSession candSession = mockSession("cand-peer", scheduleId, UUID.randomUUID(), "PARTICIPANT", "candidate2@rikkeijobs.test");

        handler.afterConnectionEstablished(hostSession);
        handler.afterConnectionEstablished(candSession);

        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "ADMIT_PARTICIPANT",
                "targetPeerId", "cand-peer")));

        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "MEDIA_STATE",
                "micOn", true,
                "camOn", true,
                "screenSharing", true,
                "screenStreamId", "host-screen-1")));

        handler.handleTextMessage(candSession, textMsg(Map.of(
                "type", "MEDIA_STATE",
                "micOn", true,
                "camOn", true,
                "screenSharing", true,
                "screenStreamId", "cand-screen-2")));

        List<Map<String, Object>> hostEvents = sentMessages(hostSession);
        assertThat(hostEvents).anyMatch(m ->
                "SCREEN_SHARE_PREEMPTED".equals(m.get("type"))
                        && "cand-peer".equals(m.get("byPeerId"))
                        && "candidate2@rikkeijobs.test".equals(m.get("byDisplayName")));
        assertThat(hostEvents).anyMatch(m ->
                "MEDIA_STATE".equals(m.get("type"))
                        && "cand-peer".equals(m.get("peerId"))
                        && Boolean.TRUE.equals(m.get("screenSharing"))
                        && "cand-screen-2".equals(m.get("screenStreamId")));
    }

    @Test
    void rejectedParticipant_cannotReconnectWithSameToken() throws Exception {
        InterviewRoomSignalingHandler tokenAwareHandler = new InterviewRoomSignalingHandler(null, tokenService);
        InterviewRoomHandshakeInterceptor interceptor = new InterviewRoomHandshakeInterceptor(tokenService);

        UUID scheduleId = UUID.randomUUID();
        UUID hostUserId = UUID.randomUUID();
        UUID candUserId = UUID.randomUUID();
        String candToken = tokenService.issueRoomToken(scheduleId, candUserId, "PARTICIPANT", "Ứng viên B");

        WebSocketSession hostSession = mockSession("host-1", scheduleId, hostUserId, "HOST", "HR Lead");
        WebSocketSession candSession = mockSession("cand-1", scheduleId, candUserId, "PARTICIPANT", "Ứng viên B");

        tokenAwareHandler.afterConnectionEstablished(hostSession);
        tokenAwareHandler.afterConnectionEstablished(candSession);

        tokenAwareHandler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "REJECT_PARTICIPANT",
                "targetPeerId", "cand-1",
                "reason", "Không phù hợp")));

        assertThat(sentMessages(candSession)).anyMatch(m -> "REJECTED".equals(m.get("type")));
        verify(candSession).close(CloseStatus.NORMAL);

        // Handshake must reject the revoked participant's 4h token
        ServerHttpRequest reconnectReq = mock(ServerHttpRequest.class);
        ServerHttpResponse reconnectRes = mock(ServerHttpResponse.class);
        when(reconnectReq.getURI()).thenReturn(URI.create("http://localhost:8086/ws/interviews?token=" + candToken));
        assertThat(interceptor.beforeHandshake(reconnectReq, reconnectRes, mock(WebSocketHandler.class), new HashMap<>()))
                .isFalse();

        // Even if WS reaches afterConnectionEstablished directly, it must be rejected immediately
        WebSocketSession candReconnect = mockSession("cand-2", scheduleId, candUserId, "PARTICIPANT", "Ứng viên B");
        tokenAwareHandler.afterConnectionEstablished(candReconnect);
        assertThat(tokenAwareHandler.getWaitingCount(scheduleId)).isEqualTo(0);
        assertThat(tokenAwareHandler.getAdmittedCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(candReconnect)).anyMatch(m -> "REJECTED".equals(m.get("type")));
        verify(candReconnect).close(any(CloseStatus.class));
    }

    @Test
    void abnormallyDisconnectedAdmittedCandidate_reconnectsDirectlyAsAdmitted() throws Exception {
        UUID scheduleId = UUID.randomUUID();
        UUID hostUserId = UUID.randomUUID();
        UUID candUserId = UUID.randomUUID();

        WebSocketSession hostSession = mockSession("host-1", scheduleId, hostUserId, "HOST", "HR Lead");
        WebSocketSession candFirst = mockSession("cand-1", scheduleId, candUserId, "PARTICIPANT", "Ứng viên A");

        handler.afterConnectionEstablished(hostSession);
        handler.afterConnectionEstablished(candFirst);

        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "ADMIT_PARTICIPANT",
                "targetPeerId", "cand-1")));
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(2);

        // Transient/abnormal disconnect (e.g., network drop 1006)
        handler.afterConnectionClosed(candFirst, CloseStatus.SESSION_NOT_RELIABLE);
        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(1);

        // Candidate reconnects -> restored directly as ADMITTED without waiting room
        WebSocketSession candSecond = mockSession("cand-2", scheduleId, candUserId, "PARTICIPANT", "Ứng viên A");
        handler.afterConnectionEstablished(candSecond);

        assertThat(handler.getAdmittedCount(scheduleId)).isEqualTo(2);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(0);
        assertThat(sentMessages(candSecond)).anyMatch(m ->
                "ROOM_STATE".equals(m.get("type")) && "ADMITTED".equals(m.get("status")));

        // Host moves candidate to waiting room, then candidate disconnects -> must return to WAITING
        handler.handleTextMessage(hostSession, textMsg(Map.of(
                "type", "MOVE_TO_WAITING",
                "targetPeerId", "cand-2")));
        handler.afterConnectionClosed(candSecond, CloseStatus.SESSION_NOT_RELIABLE);
        WebSocketSession candThird = mockSession("cand-3", scheduleId, candUserId, "PARTICIPANT", "Ứng viên A");
        handler.afterConnectionEstablished(candThird);
        assertThat(handler.getWaitingCount(scheduleId)).isEqualTo(1);
        assertThat(sentMessages(candThird)).anyMatch(m ->
                "ROOM_STATE".equals(m.get("type")) && "WAITING".equals(m.get("status")));
    }

    @Test
    void tokenRevocation_expiresAfterTtlAndClearsOnRoomClose() {
        var mutableClock = new java.time.Clock() {
            private Instant current = FIXED_NOW;
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return current; }
            void advanceSeconds(long seconds) { current = current.plusSeconds(seconds); }
        };
        InterviewRoomTokenService expiringService = new InterviewRoomTokenService(SECRET, mutableClock);
        UUID scheduleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        expiringService.revokeParticipantToken(scheduleId, userId);
        assertThat(expiringService.isParticipantRevoked(scheduleId, userId)).isTrue();

        // After 4h TTL, revocation expires automatically
        mutableClock.advanceSeconds(4 * 3600L + 1);
        assertThat(expiringService.isParticipantRevoked(scheduleId, userId)).isFalse();

        // closeRoom clears revocations for the schedule
        expiringService.revokeParticipantToken(scheduleId, userId);
        InterviewRoomSignalingHandler tokenHandler = new InterviewRoomSignalingHandler(null, expiringService);
        tokenHandler.closeRoom(scheduleId, "Done");
        assertThat(expiringService.isParticipantRevoked(scheduleId, userId)).isFalse();
    }

    @Test
    void handshakeInterceptor_rejectsClosedOrExpiredJobOnReconnect() {
        UUID scheduleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        String roomToken = tokenService.issueRoomToken(scheduleId, userId, "HOST", "HR Lead");

        var scheduleRepo = mock(com.example.recruitment_service.repository.InterviewScheduleRepository.class);
        var jobClient = mock(com.example.recruitment_service.integration.JobServiceClient.class);

        var rec = new com.example.recruitment_service.entity.Recruitment();
        rec.setJob_id(jobId);
        var round = new com.example.recruitment_service.entity.InterviewRound();
        round.setRecruitment(rec);
        var schedule = new com.example.recruitment_service.entity.InterviewSchedule();
        schedule.setId(scheduleId);
        schedule.setRound(round);
        schedule.setStatus(com.example.recruitment_service.enums.InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepo.findWithDetailsById(scheduleId)).thenReturn(java.util.Optional.of(schedule));
        when(jobClient.getJobInternal(jobId)).thenReturn(
                new com.example.recruitment_service.integration.JobServiceClient.JobDetails(
                        "CLOSED", FIXED_NOW, UUID.randomUUID(), List.of()));

        InterviewRoomHandshakeInterceptor interceptor = new InterviewRoomHandshakeInterceptor(tokenService, scheduleRepo);
        interceptor.setJobServiceClient(jobClient);

        ServerHttpRequest req = mock(ServerHttpRequest.class);
        when(req.getHeaders()).thenReturn(new org.springframework.http.HttpHeaders());
        when(req.getURI()).thenReturn(URI.create("ws://localhost:8086/ws/interviews?token=" + roomToken));
        ServerHttpResponse res = mock(ServerHttpResponse.class);

        boolean allowed = interceptor.beforeHandshake(req, res, mock(WebSocketHandler.class), new HashMap<>());
        assertThat(allowed).isFalse();
        verify(res).setStatusCode(HttpStatus.CONFLICT);
    }

    private WebSocketSession mockSession(
            String id,
            UUID scheduleId,
            UUID userId,
            String roleInRoom,
            String displayName) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID, scheduleId);
        attrs.put(InterviewRoomHandshakeInterceptor.ATTR_USER_ID, userId);
        attrs.put(InterviewRoomHandshakeInterceptor.ATTR_ROLE_IN_ROOM, roleInRoom);
        attrs.put(InterviewRoomHandshakeInterceptor.ATTR_DISPLAY_NAME, displayName);
        when(session.getId()).thenReturn(id);
        when(session.getAttributes()).thenReturn(attrs);
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    private TextMessage textMsg(Map<String, Object> payload) throws Exception {
        return new TextMessage(objectMapper.writeValueAsString(payload));
    }

    private List<Map<String, Object>> sentMessages(WebSocketSession session) throws Exception {
        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeastOnce()).sendMessage(captor.capture());
        List<Map<String, Object>> parsed = new ArrayList<>();
        for (TextMessage msg : captor.getAllValues()) {
            parsed.add(objectMapper.readValue(msg.getPayload(), new TypeReference<>() {
            }));
        }
        return parsed;
    }
}
