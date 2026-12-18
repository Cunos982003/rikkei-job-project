package com.example.authservice.client;

import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

@Component
public class NotificationTemplateClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationTemplateClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;

    @Autowired
    public NotificationTemplateClient(
            @Value("${app.notification.base-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String notificationBaseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this(createRestClient(notificationBaseUrl), internalServiceToken);
    }

    NotificationTemplateClient(RestClient restClient, String internalServiceToken) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    private static RestClient createRestClient(String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        String resolved = StringUtils.hasText(baseUrl) ? baseUrl.trim().replaceAll("/+$", "") : "http://localhost:8087";
        return RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public Optional<RenderedTemplate> render(String code, Map<String, String> variables) {
        if (!StringUtils.hasText(code) || !StringUtils.hasText(internalServiceToken)) {
            return Optional.empty();
        }
        try {
            RenderEnvelope envelope = restClient.post()
                    .uri("/api/v1/notifications/internal/email-templates/{code}/render", code.trim().toUpperCase())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .body(variables != null ? variables : Map.of())
                    .retrieve()
                    .body(RenderEnvelope.class);

            if (envelope == null || envelope.data() == null) {
                return Optional.empty();
            }
            RenderData data = envelope.data();
            if (StringUtils.hasText(data.error()) || !StringUtils.hasText(data.subject()) || !StringUtils.hasText(data.body())) {
                log.warn("Notification template {} returned invalid/error payload ({}), using fallback", code, data.error());
                return Optional.empty();
            }
            return Optional.of(new RenderedTemplate(data.subject(), data.body()));
        } catch (Exception ex) {
            log.warn("Unable to fetch email template {} from notification-service ({}), using fallback", code, ex.getMessage());
            return Optional.empty();
        }
    }

    public record RenderedTemplate(String subject, String body) {
    }

    private record RenderData(String subject, String body, String error) {
    }

    private record RenderEnvelope(Boolean success, RenderData data) {
    }
}
