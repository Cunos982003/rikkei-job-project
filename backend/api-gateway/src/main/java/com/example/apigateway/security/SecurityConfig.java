package com.example.apigateway.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    private static final String DEFAULT_DEV_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Bean
    SecurityFilterChain gatewaySecurity(HttpSecurity http, StringRedisTemplate redis,
            Environment environment,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor,
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.enforce-strong-secret:true}") boolean enforceStrongSecret,
            @Value("${app.gateway.rate-limit-per-minute}") int limit,
            @Value("${app.gateway.auth-rate-limit-per-minute:20}") int authRateLimit,
            @Value("${app.gateway.rate-limit-fail-open:true}") boolean rateLimitFailOpen,
            @Value("${app.gateway.auth-fallback-rate-limit-per-minute:10}") int authFallbackLimit) throws Exception {
        validateGatewaySecretIfProd(environment, secret, enforceStrongSecret);
        MeterRegistry meterRegistry = meterRegistryProvider.getIfAvailable();
        JwtAuthenticationFilter jwt = new JwtAuthenticationFilter(secret, redis, meterRegistry);
        MaintenanceModeFilter maintenanceMode = new MaintenanceModeFilter(redis);
        RateLimitFilter.IpRateLimitFilter ipRateLimit = new RateLimitFilter.IpRateLimitFilter(
                redis, limit, authRateLimit, rateLimitFailOpen, authFallbackLimit, meterRegistry, failOpenMonitor);
        RateLimitFilter.UserRateLimitFilter userRateLimit = new RateLimitFilter.UserRateLimitFilter(
                redis, limit, authRateLimit, rateLimitFailOpen, authFallbackLimit, meterRegistry, failOpenMonitor);
        return http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(
                                (request, response, ex) -> {
                                    GatewayMetricsConfig.recordAuthFailure(meterRegistry, "401");
                                    GatewayError.write(response, 401, "Yêu cầu xác thực tài khoản");
                                })
                        .accessDeniedHandler(
                                (request, response, ex) -> {
                                    GatewayMetricsConfig.recordAuthFailure(meterRegistry, "403");
                                    GatewayError.write(response, 403, "Bạn không có quyền truy cập tài nguyên này");
                                }))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/liveness",
                                "/actuator/health/readiness",
                                "/error")
                        .permitAll()
                        .requestMatchers("/actuator/prometheus")
                        .access((authenticationSupplier, context) -> {
                            boolean internalIp = isInternalNetworkIp(context.getRequest().getRemoteAddr());
                            boolean isAdmin = authenticationSupplier.get() != null
                                    && authenticationSupplier.get().isAuthenticated()
                                    && authenticationSupplier.get().getAuthorities().stream()
                                            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                            return new AuthorizationDecision(internalIp || isAdmin);
                        })
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/v1/profiles/me/internships",
                                "/api/services/profile/api/v1/profiles/me/internships").denyAll()
                        .requestMatchers(
                                "/internal/**",
                                "/auth/internal/**",
                                "/ai-career/internal/**",
                                "/ai-career/*/internal/**",
                                "/ai-career/api/v1/internal/**",
                                "/ai-career/api/v1/*/internal/**",
                                "/ai-career/actuator/**",
                                "/ai-career/h2-console/**",
                                "/ai-career/swagger-ui/**",
                                "/ai-career/v3/api-docs/**",
                                "/api/v1/internal/**",
                                "/api/v1/*/internal/**",
                                "/api/services/*/internal/**",
                                "/api/services/*/*/internal/**",
                                "/api/services/*/api/v1/internal/**",
                                "/api/services/*/api/v1/*/internal/**",
                                "/jobs/internal/**",
                                "/api/services/job/jobs/internal/**",
                                "/api/services/recruitment/integrations/**",
                                "/api/services/audit/events",
                                "/api/services/audit/internal/**",
                                "/api/services/*/actuator/**",
                                "/api/services/*/h2-console/**",
                                "/api/services/*/swagger-ui/**",
                                "/api/services/*/v3/api-docs/**").denyAll()
                        .requestMatchers(request -> {
                            String uri = request.getRequestURI();
                            if (uri == null) return false;
                            return (uri.startsWith("/ai-career/") || uri.startsWith("/api/services/"))
                                    && (uri.contains("/internal/") || uri.endsWith("/internal")
                                            || uri.contains("/actuator/") || uri.endsWith("/actuator"));
                        }).denyAll()
                        // Public Auth APIs
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/sso", "/api/v1/auth/login",
                                "/api/v1/auth/hr/login", "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/refresh", "/api/v1/auth/logout",
                                "/auth/sso", "/auth/login", "/auth/hr/login",
                                "/auth/forgot-password", "/auth/reset-password",
                                "/auth/refresh", "/auth/logout",
                                "/api/services/auth/api/v1/auth/sso", "/api/services/auth/api/v1/auth/login",
                                "/api/services/auth/api/v1/auth/hr/login",
                                "/api/services/auth/api/v1/auth/forgot-password",
                                "/api/services/auth/api/v1/auth/reset-password",
                                "/api/services/auth/api/v1/auth/refresh", "/api/services/auth/api/v1/auth/logout",
                                "/api/services/auth/auth/sso", "/api/services/auth/auth/login",
                                "/api/services/auth/auth/hr/login", "/api/services/auth/auth/forgot-password",
                                "/api/services/auth/auth/reset-password",
                                "/api/services/auth/auth/refresh", "/api/services/auth/auth/logout",
                                "/api/services/job/api/v1/auth/login",
                                "/api/v1/interviews/confirmation",
                                "/api/services/recruitment/api/v1/interviews/confirmation",
                                "/integrations/pm/evaluation-links",
                                "/evaluate/exchange",
                                "/api/v1/evaluate/exchange").permitAll()
                        // Sensitive sub-resources under /files and /jobs require authentication
                        // (CV downloads also accept short-lived HMAC signed URLs verified by profile-service SignedFileUrlService)
                        .requestMatchers(HttpMethod.GET, "/api/v1/files/minio/cvs/**")
                        .access((authentication, context) -> {
                            var currentAuth = authentication.get();
                            if (currentAuth != null && currentAuth.isAuthenticated()
                                    && !(currentAuth instanceof AnonymousAuthenticationToken)) {
                                return new AuthorizationDecision(true);
                            }
                            String exp = context.getRequest().getParameter("exp");
                            String sig = context.getRequest().getParameter("sig");
                            boolean hasSignedParams = exp != null && !exp.isBlank() && sig != null && !sig.isBlank();
                            return new AuthorizationDecision(hasSignedParams);
                        })
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/jobs/*/enrolled-interns",
                                "/jobs/*/enrolled-interns").authenticated()
                        // Narrow public GET APIs (single-segment /jobs/* prevents exposing /board, /candidates, /match, /shortlist, /invitations)
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/jobs", "/api/v1/jobs/*", "/jobs", "/jobs/*",
                                "/api/v1/skills", "/api/v1/skills/**",
                                "/api/v1/skill-catalog", "/api/v1/skill-catalog/**",
                                "/api/v1/learning/target-positions", "/api/v1/learning/target-positions/**",
                                "/api/v1/files/**",
                                "/api/v1/profiles/public/**",
                                "/api/v1/interviews/*/recording").permitAll()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/monitoring/session").permitAll()
                        .requestMatchers("/api/v1/monitoring/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(maintenanceMode, JwtAuthenticationFilter.class)
                .addFilterBefore(ipRateLimit, JwtAuthenticationFilter.class)
                .addFilterAfter(userRateLimit, JwtAuthenticationFilter.class)
                .addFilterAfter(new IdentityHeaderFilter(), RateLimitFilter.UserRateLimitFilter.class)
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.gateway.allowed-origins}") String origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Accept",
                "X-User-Id", "X-User-Role",
                "X-Service-Key", "X-Internal-Service-Token",
                "X-Correlation-Id", "x-correlation-id", "X-Request-Id", "traceparent"
        ));
        cors.setExposedHeaders(List.of(
                "X-Correlation-Id", "traceparent"
        ));
        cors.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    static boolean isInternalNetworkIp(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(remoteAddr.trim());
            return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress();
        } catch (UnknownHostException ex) {
            return false;
        }
    }

    static void validateGatewaySecretIfProd(Environment environment, String secret, boolean enforceStrongSecret) {
        if (environment == null || !environment.matchesProfiles("prod") || !enforceStrongSecret) {
            return;
        }
        String safeSecret = secret == null ? "" : secret.trim();
        if (safeSecret.isEmpty()
                || DEFAULT_DEV_SECRET.equals(safeSecret)
                || safeSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET không được để trống, dùng khóa dev mặc định hoặc ngắn hơn 32 byte trong môi trường production.");
        }
    }

    @Bean
    UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(
                    "User details service not implemented in api-gateway. Use auth-service for authentication.");
        };
    }
}
