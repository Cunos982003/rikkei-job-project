package com.example.recruitment_service.websocket;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class InterviewRoomSignalingHandler extends TextWebSocketHandler implements SubProtocolCapable {
    private static final String ROLE_HOST = "HOST";
    private static final List<String> SUPPORTED_SUBPROTOCOLS = List.of("rikkei-meet");
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;
    private final InterviewScheduleRepository scheduleRepository;
    private final InterviewRoomTokenService roomTokenService;
    private final Map<UUID, RoomState> rooms = new ConcurrentHashMap<>();

    public InterviewRoomSignalingHandler(InterviewScheduleRepository scheduleRepository) {
        this(scheduleRepository, null);
    }

    @Autowired
    public InterviewRoomSignalingHandler(
            InterviewScheduleRepository scheduleRepository,
            InterviewRoomTokenService roomTokenService) {
        this.objectMapper = new ObjectMapper();
        this.scheduleRepository = scheduleRepository;
        this.roomTokenService = roomTokenService;
    }

    @Override
    public List<String> getSubProtocols() {
        return SUPPORTED_SUBPROTOCOLS;
    }

    public InterviewRoomSignalingHandler() {
        this(null, null);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        UUID scheduleId = (UUID) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID);
        UUID userId = (UUID) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_USER_ID);
        String roleInRoom = (String) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_ROLE_IN_ROOM);
        String displayName = (String) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_DISPLAY_NAME);
        if (scheduleId == null || userId == null || !StringUtils.hasText(roleInRoom)) {
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        if (roomTokenService != null && roomTokenService.isParticipantRevoked(scheduleId, userId)) {
            sendToSession(session, Map.of(
                    "type", "REJECTED",
                    "reason", "Nhà tuyển dụng đã từ chối yêu cầu vào phòng"));
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        if (scheduleRepository != null) {
            InterviewSchedule schedule = scheduleRepository.findById(scheduleId).orElse(null);
            if (schedule != null && (schedule.getStatus() == InterviewScheduleStatus.DONE
                    || schedule.getStatus() == InterviewScheduleStatus.CANCELLED)) {
                sendToSession(session, Map.of(
                        "type", "ROOM_ENDED",
                        "endedBy", "system"));
                try {
                    session.close(new CloseStatus(4008, "Buổi phỏng vấn đã kết thúc"));
                } catch (IOException ignored) {
                    // ignore
                }
                return;
            }
        }

        RoomState room = rooms.computeIfAbsent(scheduleId, this::hydrateRoomState);
        ParticipantSession participant = new ParticipantSession(
                session.getId(),
                userId,
                roleInRoom,
                StringUtils.hasText(displayName) ? displayName : roleInRoom,
                session,
                Instant.now());

        boolean hostAlreadyPresent = false;
        boolean autoAdmit;
        List<Map<String, Object>> existingPeers = List.of();
        List<Map<String, Object>> waitingPeers = List.of();
        boolean recordingActive = false;

        synchronized (room) {
            room.admittedParticipants.entrySet().removeIf(
                    entry -> entry.getValue().session == null || !entry.getValue().session.isOpen());
            if (ROLE_HOST.equals(roleInRoom)) {
                hostAlreadyPresent = room.admittedParticipants.values().stream()
                        .anyMatch(p -> ROLE_HOST.equals(p.roleInRoom));
            }
            autoAdmit = (ROLE_HOST.equals(roleInRoom) && !hostAlreadyPresent)
                    || (!ROLE_HOST.equals(roleInRoom) && room.admittedUserIds.contains(userId));
            if (!hostAlreadyPresent) {
                if (autoAdmit) {
                    existingPeers = room.admittedSnapshotExcluding(participant.peerId);
                    room.admittedParticipants.put(participant.peerId, participant);
                    if (userId != null) {
                        room.admittedUserIds.add(userId);
                    }
                    waitingPeers = room.waitingSnapshot();
                    recordingActive = room.recordingActive;
                } else {
                    room.waitingParticipants.put(participant.peerId, participant);
                }
            }
        }

        if (hostAlreadyPresent) {
            sendToSession(session, Map.of(
                    "type", "HOST_ALREADY_IN_ROOM",
                    "message", "Phòng phỏng vấn hiện đã có người phỏng vấn rồi."));
            try {
                session.close(new CloseStatus(4009, "Đã có người phỏng vấn trong phòng"));
            } catch (IOException ignored) {
                // ignore
            }
            return;
        }

        if (autoAdmit) {
            sendToSession(session, Map.of(
                    "type", "ROOM_STATE",
                    "status", "ADMITTED",
                    "selfPeerId", participant.peerId,
                    "admittedPeers", existingPeers,
                    "waitingPeers", waitingPeers,
                    "recordingActive", recordingActive));
            broadcastToAdmittedExcluding(room, participant.peerId, Map.of(
                    "type", "PEER_JOINED",
                    "peer", participant.toSummary()));
        } else {
            sendToSession(session, Map.of(
                    "type", "ROOM_STATE",
                    "status", "WAITING",
                    "selfPeerId", participant.peerId,
                    "admittedPeers", List.of(),
                    "waitingPeers", List.of()));
            notifyHostsWaitingList(room);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        UUID scheduleId = (UUID) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID);
        if (scheduleId == null) {
            return;
        }
        RoomState room = rooms.get(scheduleId);
        if (room == null) {
            return;
        }

        Map<String, Object> payload;
        try {
            payload = objectMapper.readValue(message.getPayload(), MAP_TYPE);
        } catch (Exception ex) {
            sendError(session, "Invalid signaling payload");
            return;
        }

        String type = asString(payload.get("type"));
        if (!StringUtils.hasText(type)) {
            return;
        }

        ParticipantSession sender = room.findParticipant(session.getId());
        if (sender == null) {
            return;
        }

        switch (type) {
            case "ADMIT_PARTICIPANT" -> handleAdmit(scheduleId, room, sender, payload);
            case "REJECT_PARTICIPANT" -> handleReject(scheduleId, room, sender, payload);
            case "MOVE_TO_WAITING" -> handleMoveToWaiting(scheduleId, room, sender, payload);
            case "OFFER", "ANSWER", "ICE_CANDIDATE" -> handleWebRtcRelay(room, sender, type, payload);
            case "MEDIA_STATE" -> handleMediaState(room, sender, payload);
            case "RECORDING_STATE" -> handleRecordingState(scheduleId, room, sender, payload);
            case "CHAT_MESSAGE" -> handleChatMessage(room, sender, payload);
            case "END_ROOM" -> handleEndRoom(scheduleId, room, sender);
            case "PING" -> { /* WebSocket keepalive */ }
            default -> sendError(session, "Unsupported message type: " + type);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID scheduleId = (UUID) session.getAttributes().get(InterviewRoomHandshakeInterceptor.ATTR_SCHEDULE_ID);
        if (scheduleId == null) {
            return;
        }
        RoomState room = rooms.get(scheduleId);
        if (room == null) {
            return;
        }

        boolean removedAdmitted;
        boolean removedWaiting;
        boolean emptyRoom;
        boolean recordingStoppedOnDisconnect = false;
        boolean removedAdmittedUserId = false;
        synchronized (room) {
            ParticipantSession removedSession = room.admittedParticipants.remove(session.getId());
            removedAdmitted = removedSession != null;
            boolean explicitNormalLeave = status != null && status.getCode() == CloseStatus.NORMAL.getCode();
            if (explicitNormalLeave && removedSession != null && removedSession.userId != null
                    && !ROLE_HOST.equals(removedSession.roleInRoom)) {
                removedAdmittedUserId = room.admittedUserIds.remove(removedSession.userId);
            }
            removedWaiting = room.waitingParticipants.remove(session.getId()) != null;
            emptyRoom = room.admittedParticipants.isEmpty() && room.waitingParticipants.isEmpty();
            if (emptyRoom) {
                if (room.recordingActive) {
                    room.recordingActive = false;
                    recordingStoppedOnDisconnect = true;
                }
            } else if (removedAdmitted && room.recordingActive) {
                boolean anyHostLeft = room.admittedParticipants.values().stream()
                        .anyMatch(p -> ROLE_HOST.equals(p.roleInRoom));
                if (!anyHostLeft) {
                    room.recordingActive = false;
                    recordingStoppedOnDisconnect = true;
                }
            }
            if (emptyRoom) {
                rooms.remove(scheduleId, room);
            }
        }

        if (recordingStoppedOnDisconnect || removedAdmittedUserId) {
            persistRoomState(scheduleId, room);
        }
        if (emptyRoom) {
            return;
        }
        if (removedAdmitted) {
            broadcastToAdmittedExcluding(room, session.getId(), Map.of(
                    "type", "PEER_LEFT",
                    "peerId", session.getId()));
            if (recordingStoppedOnDisconnect) {
                broadcastToAllAdmitted(room, Map.of(
                        "type", "RECORDING_STATE",
                        "recordingActive", false,
                        "byPeerId", session.getId()));
            }
        }
        if (removedWaiting) {
            notifyHostsWaitingList(room);
        }
    }

    private void handleAdmit(UUID scheduleId, RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        if (!ROLE_HOST.equals(sender.roleInRoom)) {
            sendError(sender.session, "Only host can admit participants");
            return;
        }
        boolean admitAll = Boolean.TRUE.equals(payload.get("targetAll"));
        String targetPeerId = asString(payload.get("targetPeerId"));

        List<ParticipantSession> newlyAdmitted = new ArrayList<>();
        synchronized (room) {
            if (admitAll) {
                newlyAdmitted.addAll(room.waitingParticipants.values());
                for (ParticipantSession p : newlyAdmitted) {
                    room.waitingParticipants.remove(p.peerId);
                    room.admittedParticipants.put(p.peerId, p);
                    if (p.userId != null) {
                        room.admittedUserIds.add(p.userId);
                    }
                }
            } else if (StringUtils.hasText(targetPeerId)) {
                ParticipantSession target = room.waitingParticipants.remove(targetPeerId);
                if (target != null) {
                    room.admittedParticipants.put(target.peerId, target);
                    if (target.userId != null) {
                        room.admittedUserIds.add(target.userId);
                    }
                    newlyAdmitted.add(target);
                }
            }
        }

        for (ParticipantSession target : newlyAdmitted) {
            if (roomTokenService != null && target.userId != null) {
                roomTokenService.clearParticipantRevocation(scheduleId, target.userId);
            }
            List<Map<String, Object>> peersForTarget;
            boolean recordingActive;
            synchronized (room) {
                peersForTarget = room.admittedSnapshotExcluding(target.peerId);
                recordingActive = room.recordingActive;
            }
            sendToSession(target.session, Map.of(
                    "type", "ADMITTED",
                    "selfPeerId", target.peerId,
                    "admittedPeers", peersForTarget,
                    "recordingActive", recordingActive));
            broadcastToAdmittedExcluding(room, target.peerId, Map.of(
                    "type", "PEER_JOINED",
                    "peer", target.toSummary()));
        }
        if (!newlyAdmitted.isEmpty()) {
            persistRoomState(scheduleId, room);
            notifyHostsWaitingList(room);
        }
    }

    private void handleReject(UUID scheduleId, RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        if (!ROLE_HOST.equals(sender.roleInRoom)) {
            sendError(sender.session, "Only host can reject participants");
            return;
        }
        String targetPeerId = asString(payload.get("targetPeerId"));
        if (!StringUtils.hasText(targetPeerId) || targetPeerId.equals(sender.peerId)) {
            return;
        }

        ParticipantSession removedWaiting;
        ParticipantSession removedAdmitted;
        synchronized (room) {
            removedWaiting = room.waitingParticipants.remove(targetPeerId);
            removedAdmitted = room.admittedParticipants.remove(targetPeerId);
            ParticipantSession removed = removedWaiting != null ? removedWaiting : removedAdmitted;
            if (removed != null && removed.userId != null) {
                room.admittedUserIds.remove(removed.userId);
            }
        }

        ParticipantSession target = removedWaiting != null ? removedWaiting : removedAdmitted;
        if (target == null) {
            return;
        }
        if (roomTokenService != null && target.userId != null) {
            roomTokenService.revokeParticipantToken(scheduleId, target.userId);
        }
        String reason = asString(payload.get("reason"));
        sendToSession(target.session, Map.of(
                "type", "REJECTED",
                "reason", StringUtils.hasText(reason) ? reason : "Nhà tuyển dụng đã từ chối yêu cầu vào phòng"));
        closeQuietly(target.session, CloseStatus.NORMAL);

        if (removedAdmitted != null) {
            broadcastToAdmittedExcluding(room, target.peerId, Map.of(
                    "type", "PEER_LEFT",
                    "peerId", target.peerId));
        }
        persistRoomState(scheduleId, room);
        notifyHostsWaitingList(room);
    }

    private void handleMoveToWaiting(UUID scheduleId, RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        if (!ROLE_HOST.equals(sender.roleInRoom)) {
            sendError(sender.session, "Only host can move participants to waiting room");
            return;
        }
        String targetPeerId = asString(payload.get("targetPeerId"));
        if (!StringUtils.hasText(targetPeerId) || targetPeerId.equals(sender.peerId)) {
            return;
        }

        ParticipantSession moved;
        synchronized (room) {
            ParticipantSession candidate = room.admittedParticipants.get(targetPeerId);
            if (candidate == null || ROLE_HOST.equals(candidate.roleInRoom)) {
                return;
            }
            moved = room.admittedParticipants.remove(targetPeerId);
            if (moved.userId != null) {
                room.admittedUserIds.remove(moved.userId);
            }
            room.waitingParticipants.put(moved.peerId, moved);
        }

        sendToSession(moved.session, Map.of(
                "type", "MOVED_TO_WAITING",
                "reason", "Nhà tuyển dụng đã chuyển bạn về phòng chờ"));
        broadcastToAdmittedExcluding(room, moved.peerId, Map.of(
                "type", "PEER_LEFT",
                "peerId", moved.peerId));
        persistRoomState(scheduleId, room);
        notifyHostsWaitingList(room);
    }

    private void handleWebRtcRelay(
            RoomState room,
            ParticipantSession sender,
            String type,
            Map<String, Object> payload) {
        if (!room.isAdmitted(sender.peerId)) {
            sendError(sender.session, "Waiting participants cannot exchange media signaling");
            return;
        }
        String targetPeerId = asString(payload.get("targetPeerId"));
        if (!StringUtils.hasText(targetPeerId)) {
            return;
        }
        ParticipantSession target = room.admittedParticipants.get(targetPeerId);
        if (target == null) {
            return;
        }

        Map<String, Object> relayed = new LinkedHashMap<>();
        relayed.put("type", type);
        relayed.put("fromPeerId", sender.peerId);
        if (payload.containsKey("sdp")) {
            relayed.put("sdp", payload.get("sdp"));
        }
        if (payload.containsKey("candidate")) {
            relayed.put("candidate", payload.get("candidate"));
        }
        sendToSession(target.session, relayed);
    }

    private void handleRecordingState(UUID scheduleId, RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        if (!ROLE_HOST.equals(sender.roleInRoom)) {
            sendError(sender.session, "Only host can control recording state");
            return;
        }
        boolean active = Boolean.TRUE.equals(payload.get("recordingActive"));
        synchronized (room) {
            room.recordingActive = active;
        }
        persistRoomState(scheduleId, room);
        Map<String, Object> msg = Map.of(
                "type", "RECORDING_STATE",
                "recordingActive", active,
                "byPeerId", sender.peerId);
        for (ParticipantSession p : room.admittedParticipants.values()) {
            sendToSession(p.session, msg);
        }
    }

    private RoomState hydrateRoomState(UUID scheduleId) {
        RoomState state = new RoomState();
        if (scheduleRepository == null) {
            return state;
        }
        try {
            scheduleRepository.findById(scheduleId).ifPresent(schedule -> {
                state.recordingActive = schedule.isRecordingActive();
                String raw = schedule.getAdmittedUserIds();
                if (StringUtils.hasText(raw)) {
                    for (String part : raw.split(",")) {
                        String trimmed = part.trim();
                        if (!trimmed.isEmpty()) {
                            try {
                                state.admittedUserIds.add(UUID.fromString(trimmed));
                            } catch (IllegalArgumentException ignored) {
                                // Ignore malformed UUID entry
                            }
                        }
                    }
                }
            });
        } catch (Exception ex) {
            log.debug("Failed hydrating room state for {}: {}", scheduleId, ex.getMessage());
        }
        return state;
    }

    private void persistRoomState(UUID scheduleId, RoomState room) {
        persistRoomState(scheduleId, room, false);
    }

    private void persistRoomState(UUID scheduleId, RoomState room, boolean markDone) {
        if (scheduleRepository == null) {
            return;
        }
        try {
            String serialized;
            boolean recActive;
            synchronized (room) {
                serialized = room.admittedUserIds.stream()
                        .map(UUID::toString)
                        .collect(java.util.stream.Collectors.joining(","));
                recActive = room.recordingActive;
            }
            scheduleRepository.findById(scheduleId).ifPresent(schedule -> {
                schedule.setAdmittedUserIds(serialized);
                schedule.setRecordingActive(recActive);
                if (markDone && schedule.getStatus() != InterviewScheduleStatus.CANCELLED) {
                    schedule.setStatus(InterviewScheduleStatus.DONE);
                }
                scheduleRepository.save(schedule);
            });
        } catch (Exception ex) {
            log.warn("Failed persisting room state for {}: {}", scheduleId, ex.getMessage());
        }
    }

    private void handleMediaState(RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        boolean wasSharing = sender.screenSharing;
        if (payload.containsKey("micOn")) {
            sender.micOn = Boolean.TRUE.equals(payload.get("micOn"));
        }
        if (payload.containsKey("camOn")) {
            sender.camOn = Boolean.TRUE.equals(payload.get("camOn"));
        }
        if (payload.containsKey("screenSharing")) {
            sender.screenSharing = Boolean.TRUE.equals(payload.get("screenSharing"));
        }
        if (payload.containsKey("screenStreamId")) {
            String rawStreamId = asString(payload.get("screenStreamId"));
            sender.screenStreamId = StringUtils.hasText(rawStreamId) ? rawStreamId.trim() : null;
        }
        if (!sender.screenSharing) {
            sender.screenStreamId = null;
        }

        List<ParticipantSession> preemptedPresenters = List.of();
        if (!wasSharing && sender.screenSharing && room.isAdmitted(sender.peerId)) {
            synchronized (room) {
                preemptedPresenters = room.admittedParticipants.values().stream()
                        .filter(p -> !p.peerId.equals(sender.peerId) && p.screenSharing)
                        .toList();
                for (ParticipantSession prev : preemptedPresenters) {
                    prev.screenSharing = false;
                    prev.screenStreamId = null;
                }
            }
        }

        for (ParticipantSession prev : preemptedPresenters) {
            sendToSession(prev.session, Map.of(
                    "type", "SCREEN_SHARE_PREEMPTED",
                    "byPeerId", sender.peerId,
                    "byDisplayName", sender.displayName));
            Map<String, Object> clearedEvent = new LinkedHashMap<>();
            clearedEvent.put("type", "MEDIA_STATE");
            clearedEvent.put("peerId", prev.peerId);
            clearedEvent.put("micOn", prev.micOn);
            clearedEvent.put("camOn", prev.camOn);
            clearedEvent.put("screenSharing", false);
            clearedEvent.put("screenStreamId", null);
            broadcastToAdmittedExcluding(room, prev.peerId, clearedEvent);
        }

        if (room.isAdmitted(sender.peerId)) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "MEDIA_STATE");
            event.put("peerId", sender.peerId);
            event.put("micOn", sender.micOn);
            event.put("camOn", sender.camOn);
            event.put("screenSharing", sender.screenSharing);
            event.put("screenStreamId", sender.screenStreamId);
            broadcastToAdmittedExcluding(room, sender.peerId, event);
        }
    }

    private void handleChatMessage(RoomState room, ParticipantSession sender, Map<String, Object> payload) {
        if (!room.isAdmitted(sender.peerId)) {
            sendError(sender.session, "Waiting participants cannot send room chat messages");
            return;
        }
        String content = asString(payload.get("content"));
        if (!StringUtils.hasText(content)) {
            return;
        }
        String trimmed = content.trim();
        if (trimmed.length() > 2000) {
            trimmed = trimmed.substring(0, 2000);
        }
        Map<String, Object> chatEvent = Map.of(
                "type", "CHAT_MESSAGE",
                "id", UUID.randomUUID().toString(),
                "fromPeerId", sender.peerId,
                "senderName", sender.displayName,
                "roleInRoom", sender.roleInRoom,
                "content", trimmed,
                "sentAt", Instant.now().toString());
        broadcastToAllAdmitted(room, chatEvent);
    }

    private void handleEndRoom(UUID scheduleId, RoomState room, ParticipantSession sender) {
        if (!ROLE_HOST.equals(sender.roleInRoom)) {
            sendError(sender.session, "Only host can end the interview room");
            return;
        }
        List<ParticipantSession> allSessions = new ArrayList<>();
        synchronized (room) {
            allSessions.addAll(room.admittedParticipants.values());
            allSessions.addAll(room.waitingParticipants.values());
            room.admittedParticipants.clear();
            room.waitingParticipants.clear();
            room.recordingActive = false;
            rooms.remove(scheduleId, room);
        }
        persistRoomState(scheduleId, room, true);
        if (roomTokenService != null) {
            roomTokenService.clearScheduleRevocations(scheduleId);
        }

        Map<String, Object> endedEvent = Map.of(
                "type", "ROOM_ENDED",
                "endedBy", sender.displayName);
        for (ParticipantSession p : allSessions) {
            sendToSession(p.session, endedEvent);
            closeQuietly(p.session, CloseStatus.NORMAL);
        }
    }

    private void notifyHostsWaitingList(RoomState room) {
        List<Map<String, Object>> waitingSnapshot;
        List<ParticipantSession> hosts;
        synchronized (room) {
            waitingSnapshot = room.waitingSnapshot();
            hosts = room.admittedParticipants.values().stream()
                    .filter(p -> ROLE_HOST.equals(p.roleInRoom))
                    .toList();
        }
        Map<String, Object> event = Map.of(
                "type", "WAITING_LIST_UPDATED",
                "waitingPeers", waitingSnapshot);
        for (ParticipantSession host : hosts) {
            sendToSession(host.session, event);
        }
    }

    private void broadcastToAdmittedExcluding(RoomState room, String excludedPeerId, Map<String, Object> payload) {
        List<ParticipantSession> recipients;
        synchronized (room) {
            recipients = room.admittedParticipants.values().stream()
                    .filter(p -> !p.peerId.equals(excludedPeerId))
                    .toList();
        }
        for (ParticipantSession recipient : recipients) {
            sendToSession(recipient.session, payload);
        }
    }

    private void broadcastToAllAdmitted(RoomState room, Map<String, Object> payload) {
        List<ParticipantSession> recipients;
        synchronized (room) {
            recipients = List.copyOf(room.admittedParticipants.values());
        }
        for (ParticipantSession recipient : recipients) {
            sendToSession(recipient.session, payload);
        }
    }

    private void sendError(WebSocketSession session, String message) {
        sendToSession(session, Map.of("type", "ERROR", "message", message));
    }

    private void sendToSession(WebSocketSession session, Map<String, Object> payload) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(json));
                }
            }
        } catch (IOException ex) {
            log.debug("Failed to send WebSocket message to session {}: {}", session.getId(), ex.getMessage());
        }
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            if (session != null && session.isOpen()) {
                session.close(status);
            }
        } catch (IOException ignored) {
        }
    }

    private static String asString(Object value) {
        return value instanceof String str ? str : null;
    }

    public void closeRoom(UUID scheduleId, String reason) {
        if (scheduleId == null) {
            return;
        }
        if (roomTokenService != null) {
            roomTokenService.clearScheduleRevocations(scheduleId);
        }
        RoomState room = rooms.remove(scheduleId);
        if (room == null) {
            return;
        }
        String effectiveReason = StringUtils.hasText(reason) ? reason : "Buổi phỏng vấn đã kết thúc";
        Map<String, Object> payload = Map.of(
                "type", "ROOM_CLOSED",
                "scheduleId", scheduleId.toString(),
                "reason", effectiveReason);
        List<ParticipantSession> participants = new ArrayList<>();
        synchronized (room) {
            participants.addAll(room.admittedParticipants.values());
            participants.addAll(room.waitingParticipants.values());
            room.admittedParticipants.clear();
            room.waitingParticipants.clear();
            room.admittedUserIds.clear();
        }
        for (ParticipantSession participant : participants) {
            sendToSession(participant.session, payload);
            closeQuietly(participant.session, new CloseStatus(4000, "Interview completed"));
        }
        log.info("Closed live interview room {} and cleared {} participant session(s)", scheduleId, participants.size());
    }

    int getAdmittedCount(UUID scheduleId) {
        RoomState room = rooms.get(scheduleId);
        return room == null ? 0 : room.admittedParticipants.size();
    }

    int getWaitingCount(UUID scheduleId) {
        RoomState room = rooms.get(scheduleId);
        return room == null ? 0 : room.waitingParticipants.size();
    }

    private static final class RoomState {
        private final Map<String, ParticipantSession> admittedParticipants = new ConcurrentHashMap<>();
        private final Map<String, ParticipantSession> waitingParticipants = new ConcurrentHashMap<>();
        private final java.util.Set<UUID> admittedUserIds = ConcurrentHashMap.newKeySet();
        private volatile boolean recordingActive = false;

        boolean isAdmitted(String peerId) {
            return admittedParticipants.containsKey(peerId);
        }

        ParticipantSession findParticipant(String peerId) {
            ParticipantSession admitted = admittedParticipants.get(peerId);
            return admitted != null ? admitted : waitingParticipants.get(peerId);
        }

        List<Map<String, Object>> admittedSnapshotExcluding(String excludedPeerId) {
            return admittedParticipants.values().stream()
                    .filter(p -> !p.peerId.equals(excludedPeerId))
                    .map(ParticipantSession::toSummary)
                    .toList();
        }

        List<Map<String, Object>> waitingSnapshot() {
            return waitingParticipants.values().stream()
                    .sorted((a, b) -> a.joinedAt.compareTo(b.joinedAt))
                    .map(ParticipantSession::toSummary)
                    .toList();
        }
    }

    private static final class ParticipantSession {
        private final String peerId;
        private final UUID userId;
        private final String roleInRoom;
        private final String displayName;
        private final WebSocketSession session;
        private final Instant joinedAt;
        private volatile boolean micOn = true;
        private volatile boolean camOn = true;
        private volatile boolean screenSharing = false;
        private volatile String screenStreamId = null;

        private ParticipantSession(
                String peerId,
                UUID userId,
                String roleInRoom,
                String displayName,
                WebSocketSession session,
                Instant joinedAt) {
            this.peerId = peerId;
            this.userId = userId;
            this.roleInRoom = roleInRoom;
            this.displayName = displayName;
            this.session = session;
            this.joinedAt = joinedAt;
        }

        Map<String, Object> toSummary() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("peerId", peerId);
            map.put("userId", userId.toString());
            map.put("roleInRoom", roleInRoom);
            map.put("displayName", displayName);
            map.put("micOn", micOn);
            map.put("camOn", camOn);
            map.put("screenSharing", screenSharing);
            map.put("screenStreamId", screenStreamId);
            map.put("joinedAt", joinedAt.toString());
            return map;
        }
    }
}
