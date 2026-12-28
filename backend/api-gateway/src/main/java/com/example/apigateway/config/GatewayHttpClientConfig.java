package com.example.apigateway.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/**
 * Configures downstream HTTP connect and read timeouts for Spring Cloud Gateway WebMVC
 * while keeping longer read timeouts for SSE notifications, interview recordings, and file streams.
 */
@Configuration
public class GatewayHttpClientConfig {

    private static final Pattern INTERVIEW_RECORDING_PATH = Pattern.compile(
            "^(/api/services/recruitment)?/api/v1/interviews/[^/]+/recording/?$");

    @Bean
    @Primary
    public ClientHttpRequestFactory gatewayClientHttpRequestFactory(
            @Value("${app.gateway.http-client.connect-timeout:3s}") Duration connectTimeout,
            @Value("${app.gateway.http-client.read-timeout:30s}") Duration defaultReadTimeout,
            @Value("${app.gateway.http-client.streaming-read-timeout:35m}") Duration streamingReadTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        JdkClientHttpRequestFactory defaultFactory = new JdkClientHttpRequestFactory(httpClient);
        defaultFactory.setReadTimeout(defaultReadTimeout);

        JdkClientHttpRequestFactory streamingFactory = new JdkClientHttpRequestFactory(httpClient);
        streamingFactory.setReadTimeout(streamingReadTimeout);

        return (URI uri, HttpMethod httpMethod) -> {
            ClientHttpRequestFactory delegate = isStreamingPath(uri != null ? uri.getPath() : null)
                    ? streamingFactory
                    : defaultFactory;
            ClientHttpRequest request = delegate.createRequest(uri, httpMethod);
            return request;
        };
    }

    static boolean isStreamingPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        return "/api/v1/notifications/stream".equals(path)
                || "/api/services/notification/api/v1/notifications/stream".equals(path)
                || INTERVIEW_RECORDING_PATH.matcher(path).matches()
                || path.startsWith("/api/v1/files/")
                || path.startsWith("/api/services/evidence/api/v1/files/")
                || path.startsWith("/api/services/profile/api/v1/files/");
    }
}
