package com.example.recruitment_service.websocket;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final InterviewRoomSignalingHandler signalingHandler;
    private final InterviewRoomHandshakeInterceptor handshakeInterceptor;

    public WebSocketConfig(
            InterviewRoomSignalingHandler signalingHandler,
            InterviewRoomHandshakeInterceptor handshakeInterceptor) {
        this.signalingHandler = signalingHandler;
        this.handshakeInterceptor = handshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(signalingHandler, "/ws/interviews")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }
}
