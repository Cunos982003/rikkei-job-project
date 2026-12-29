package com.example.recruitment_service.websocket;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.websocket.server.ServerContainer;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    public static final int MAX_SIGNALING_MESSAGE_BYTES = 256 * 1024;
    static final String SERVER_CONTAINER_ATTRIBUTE = "jakarta.websocket.server.ServerContainer";

    private final InterviewRoomSignalingHandler signalingHandler;
    private final InterviewRoomHandshakeInterceptor handshakeInterceptor;
    private final String[] allowedOrigins;

    public WebSocketConfig(
            InterviewRoomSignalingHandler signalingHandler,
            InterviewRoomHandshakeInterceptor handshakeInterceptor,
            @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000}") String allowedOriginsCsv) {
        this.signalingHandler = signalingHandler;
        this.handshakeInterceptor = handshakeInterceptor;
        String[] parsed = Arrays.stream((allowedOriginsCsv == null ? "" : allowedOriginsCsv).split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .filter(origin -> !"*".equals(origin))
                .toArray(String[]::new);
        this.allowedOrigins = parsed.length > 0
                ? parsed
                : new String[] {"http://localhost:5173", "http://localhost:3000"};
    }

    @Bean
    public ServletContextInitializer webSocketBufferSizeInitializer() {
        return servletContext -> {
            if (!configureServerContainer(servletContext)) {
                try {
                    servletContext.addListener(new ServletContextListener() {
                        @Override
                        public void contextInitialized(ServletContextEvent sce) {
                            configureServerContainer(sce.getServletContext());
                        }
                    });
                } catch (UnsupportedOperationException ignored) {
                    // MockServletContext in slice/mock tests without ServerContainer
                }
            }
        };
    }

    public static boolean configureServerContainer(ServletContext servletContext) {
        if (servletContext == null) {
            return false;
        }
        Object attr = servletContext.getAttribute(SERVER_CONTAINER_ATTRIBUTE);
        if (attr instanceof ServerContainer container) {
            container.setDefaultMaxTextMessageBufferSize(MAX_SIGNALING_MESSAGE_BYTES);
            container.setDefaultMaxBinaryMessageBufferSize(MAX_SIGNALING_MESSAGE_BYTES);
            return true;
        }
        return false;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(signalingHandler, "/ws/interviews")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns(allowedOrigins);
    }
}
