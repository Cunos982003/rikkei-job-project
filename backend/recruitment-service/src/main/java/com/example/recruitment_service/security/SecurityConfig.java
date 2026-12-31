package com.example.recruitment_service.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.util.StringUtils;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/ws/interviews",
                                "/ws/interviews/**")
                        .permitAll()
                        .requestMatchers("/actuator/prometheus")
                        .access((authenticationSupplier, context) -> {
                            boolean directInternalIp = !StringUtils.hasText(context.getRequest().getHeader("X-Forwarded-For"))
                                    && isInternalNetworkIp(context.getRequest().getRemoteAddr());
                            boolean isAdmin = authenticationSupplier.get() != null
                                    && authenticationSupplier.get().isAuthenticated()
                                    && authenticationSupplier.get().getAuthorities().stream()
                                            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                            return new AuthorizationDecision(directInternalIp || isAdmin);
                        })
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/interviews/*/recording").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/recruitment/applications/check").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruitment/applications/check-batch").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruitment/applications/statuses-by-job").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/recruitment/internal/**").permitAll()
                        .requestMatchers("/api/v1/recruitments/internal/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/interviews/confirmation").permitAll()
                        .requestMatchers("/error").permitAll()

                        // --- BẮT ĐẦU PHẦN THÊM MỚI CHO TT-04 ---
                        // Cho phép API lms-pm gọi sang (X-Service-Key sẽ được check ở Controller)
                        .requestMatchers(HttpMethod.POST, "/integrations/pm/evaluation-links").permitAll()
                        // Quy đổi liên kết đánh giá qua POST (tránh lộ token trên URL/GET và prefetch)
                        .requestMatchers(HttpMethod.POST, "/evaluate/exchange").permitAll()
                        // --- KẾT THÚC PHẦN THÊM MỚI CHO TT-04 ---

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/jobs/*/recruit",
                                "/api/v1/jobs/*/apply",
                                "/api/v1/me/recruitments/*/withdraw",
                                "/api/v1/me/interviews/*/pick",
                                "/api/v1/me/offers/*/accept",
                                "/api/v1/me/offers/*/decline")
                        .hasRole("CANDIDATE")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/me/active-internship",
                                "/api/v1/me/recruitments",
                                "/api/v1/me/recruitments/**",
                                "/api/v1/me/interviews",
                                "/api/v1/me/offers",
                                "/api/v1/me/offers/**",
                                "/api/v1/me/employment-records")
                        .hasRole("CANDIDATE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/staff/recruitments", "/api/v1/staff/applications",
                                "/api/v1/staff/internship-batches",
                                "/api/v1/staff/internship-batches/**",
                                "/api/v1/staff/internship-demands",
                                "/api/v1/staff/internship-placements/history")
                        .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/staff/internship-batches",
                                "/api/v1/staff/internship-placements",
                                "/api/v1/staff/internship-placements/*/cancel",
                                "/api/v1/staff/internship-placements/*/complete")
                        .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruitments/candidates/active-internships/check")
                        .hasAnyRole("HR", "STAFF", "MENTOR", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/staff/internship-batches/**")
                        .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/staff/internship-batches/**")
                        .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/admin/dashboard/**",
                                "/admin/dashboard/**")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/recruitments/*/cv-snapshot")
                        .hasAnyRole("CANDIDATE", "HR", "STAFF", "ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/interviews/*/room-access")
                        .hasAnyRole("CANDIDATE", "HR")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/recruitments/*",
                                "/api/v1/applications/*",
                                "/api/v1/recruitments/*/rounds",
                                "/api/v1/applications/*/rounds",
                                "/api/v1/jobs/*/board",
                                "/api/v1/hr/jobs/*/applicants",
                                "/api/v1/rounds/*/slots",
                                "/api/v1/reports/**",
                                "/api/v1/reports")
                        .hasAnyRole("HR", "STAFF", "ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/companies/me/interviews",
                                "/api/v1/companies/me/interview-invitations",
                                "/api/v1/companies/me/interview-history",
                                "/api/v1/companies/me/interns",
                                "/api/v1/companies/me/interns/**",
                                "/api/v1/interviews/*/recordings",
                                "/api/v1/interviews/*/recordings/stream-token",
                                "/api/v1/interviews/*/recordings/status",
                                "/api/v1/hr/applications",
                                "/api/v1/hr/applications/**",
                                "/api/v1/applications")
                        .hasRole("HR")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/recruitments/*/transition",
                                "/api/v1/recruitments/*/rounds",
                                "/api/v1/applications/*/transition",
                                "/api/v1/applications/*/rounds",
                                "/api/v1/applications/*/offer",
                                "/api/v1/recruitments/*/offer",
                                "/api/v1/applications/*/offer/confirm-onboard",
                                "/api/v1/recruitments/*/offer/confirm-onboard",
                                "/api/v1/rounds/*/slots",
                                "/api/v1/rounds/*/reschedule",
                                "/api/v1/interviews/quick-schedule",
                                "/api/v1/interviews/*/complete",
                                "/api/v1/interviews/*/recordings/segments",
                                "/api/v1/interviews/*/recordings/finalize")
                        .hasRole("HR")
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/recruitments/*/rounds/*",
                                "/api/v1/applications/*/rounds/*")
                        .hasRole("HR")
                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/api/v1/recruitments/*/rounds/*",
                                "/api/v1/applications/*/rounds/*")
                        .hasRole("HR")
                        .anyRequest().denyAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(
                    "User details service not implemented in recruitment-service. Use auth-service for authentication.");
        };
    }

    static boolean isInternalNetworkIp(String remoteAddr) {
        if (!StringUtils.hasText(remoteAddr)) {
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(remoteAddr.trim());
            return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress();
        } catch (UnknownHostException ex) {
            return false;
        }
    }
}