package com.example.notificationservice.service;

import com.example.notificationservice.dto.NotificationDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

@Slf4j
@Service
public class NotificationSseService {

    private static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;
    static final int MAX_CONNECTIONS_PER_USER = 5;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> inFlightHeartbeats = new ConcurrentHashMap<>();
    private final Executor heartbeatExecutor;

    public NotificationSseService() {
        this(null);
    }

    @Autowired
    public NotificationSseService(@Qualifier("sseHeartbeatExecutor") Executor heartbeatExecutor) {
        this.heartbeatExecutor = heartbeatExecutor;
    }

    public SseEmitter subscribe(String userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        List<SseEmitter> evicted = new java.util.ArrayList<>();
        emittersByUser.compute(userId, (ignored, existing) -> {
            CopyOnWriteArrayList<SseEmitter> list = existing != null ? existing : new CopyOnWriteArrayList<>();
            while (list.size() >= MAX_CONNECTIONS_PER_USER) {
                SseEmitter oldest = list.remove(0);
                if (oldest != null) {
                    evicted.add(oldest);
                }
            }
            list.add(emitter);
            return list;
        });
        for (SseEmitter old : evicted) {
            try {
                old.complete();
            } catch (Exception ignored) {
            }
        }

        Runnable cleanup = () -> removeEmitter(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("status", "ok")));
        } catch (IOException | IllegalStateException ex) {
            removeEmitter(userId, emitter);
        }
        return emitter;
    }

    public void sendNotificationEvent(String userId, NotificationDto notification) {
        if (userId == null || notification == null) {
            return;
        }
        List<SseEmitter> emitters = emittersByUser.get(userId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .id(notification.id() != null ? notification.id().toString() : "")
                        .name("notification")
                        .data(notification));
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(userId, emitter);
            }
        }
    }

    @Scheduled(fixedDelay = 25000)
    public void sendHeartbeat() {
        emittersByUser.forEach((userId, emitters) -> {
            if (emitters == null || emitters.isEmpty()) {
                return;
            }
            if (inFlightHeartbeats.putIfAbsent(userId, Boolean.TRUE) != null) {
                return;
            }
            Runnable task = () -> {
                try {
                    dispatchHeartbeatToUser(userId, emitters);
                } finally {
                    inFlightHeartbeats.remove(userId);
                }
            };
            if (heartbeatExecutor != null) {
                CompletableFuture.runAsync(task, heartbeatExecutor);
            } else {
                task.run();
            }
        });
    }

    protected void dispatchHeartbeatToUser(String userId, CopyOnWriteArrayList<SseEmitter> emitters) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("keepalive"));
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(userId, emitter);
            }
        }
    }

    public int activeConnectionCount(String userId) {
        List<SseEmitter> emitters = emittersByUser.get(userId);
        return emitters == null ? 0 : emitters.size();
    }

    public void closeUserConnections(String userId) {
        if (userId == null) {
            return;
        }
        CopyOnWriteArrayList<SseEmitter> emitters = emittersByUser.remove(userId);
        if (emitters == null) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    private void removeEmitter(String userId, SseEmitter emitter) {
        emittersByUser.computeIfPresent(userId, (ignored, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
