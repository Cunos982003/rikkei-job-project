package com.example.notificationservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NotificationPresenceTest {

    @Test
    void tracksOnlineViaSseAndPresencePingAndClearsOnOffline() {
        NotificationSseService service = new NotificationSseService();
        String userOnlineSse = "11111111-1111-1111-1111-111111111111";
        String userPing = "22222222-2222-2222-2222-222222222222";
        String userOffline = "33333333-3333-3333-3333-333333333333";

        SseEmitter emitter = service.subscribe(userOnlineSse);
        assertNotNull(emitter);
        service.touchPresence(userPing);

        Set<String> online = service.filterOnlineUsers(List.of(userOnlineSse, userPing, userOffline));
        assertTrue(online.contains(userOnlineSse));
        assertTrue(online.contains(userPing));
        assertFalse(online.contains(userOffline));

        service.markOffline(userOnlineSse);
        service.markOffline(userPing);

        assertFalse(service.isUserOnline(userOnlineSse));
        assertFalse(service.isUserOnline(userPing));
    }
}
