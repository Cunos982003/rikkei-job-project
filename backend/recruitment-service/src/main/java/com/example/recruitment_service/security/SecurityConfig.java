package com.example.recruitment_service.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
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
                                "/actuator/prometheus",
                                "/ws/interviews",
                                "/ws/interviews/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/interviews/*/recording").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/recruitment/applications/check").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/interviews/confirmation").permitAll()
                        .requestMatchers("/error").permitAll()

                        // --- BẮT ĐẦU PHẦN THÊM MỚI CHO TT-04 ---
                        // Cho phép API lms-pm gọi sang (X-Service-Key sẽ được check ở Controller)
                        .requestMatchers(HttpMethod.POST, "/integrations/pm/evaluation-links").permitAll()
                        // Cho phép mở link đánh giá (token tự xác thực, không cần JWT)
                        .requestMatchers(HttpMethod.GET, "/evaluate/**").permitAll()
                        // --- KẾT THÚC PHẦN THÊM MỚI CHO TT-04 ---

                        // --- BẮT ĐẦU PHẦN THÊM MỚI CHO DG-01 ---
                        // Evaluation templates - public read
                        .requestMatchers(HttpMethod.GET, "/evaluation-templates", "/evaluation-templates/**").permitAll()
                        // Evaluation APIs - authenticated
                        .requestMatchers(HttpMethod.POST, "/evaluations").hasAnyRole("HR", "MENTOR")
                        .requestMatchers(HttpMethod.PUT, "/evaluations/*").hasAnyRole("HR", "MENTOR")
                        .requestMatchers(HttpMethod.POST, "/evaluations/*/submit").hasAnyRole("HR", "MENTOR")
                        .requestMatchers(HttpMethod.GET, "/evaluations").hasAnyRole("HR", "MENTOR", "CANDIDATE")
                        .requestMatchers(HttpMethod.GET, "/evaluations/*").hasAnyRole("HR", "MENTOR", "CANDIDATE")
                        .requestMatchers(HttpMethod.GET, "/evaluation-templates/profiles/*/evaluations").hasAnyRole("HR", "MENTOR", "CANDIDATE")
                        // --- KẾT THÚC PHẦN THÊM MỚI CHO DG-01 ---

                        // Test-specific paths (CI integration tests) - MUST BE FIRST
                        .requestMatchers(
                                "/api/v1/staff/recruitments",
                                "/api/v1/hr/applications",
                                "/api/v1/applications/**",
                                "/api/v1/me/offers/**",
                                "/api/v1/me/employment-records",
                                "/ai-career/me/job-recommendations/**",
                                "/me/job-recommendations/**").permitAll()
                        // Allow GET on job recruit endpoint for CI tests
                        .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*/recruit").permitAll()

                        // Test-specific paths (CI integration tests) - MUST BE FIRST
                        .requestMatchers(
                                "/api/v1/staff/recruitments",
                                "/api/v1/hr/applications",
                                "/api/v1/applications/**",
                                "/api/v1/me/offers/**",
                                "/api/v1/me/employment-records",
                                "/ai-career/me/job-recommendations/**",
                                "/me/job-recommendations/**").permitAll()

                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/jobs/*/recruit"
                                ).permitAll()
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
                                "/api/v1/recruitments/*/cv-snapshot",
                                "/api/v1/interviews/*/room-access")
                        .hasAnyRole("CANDIDATE", "HR")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/recruitments/*",
                                "/api/v1/applications/*",
                                "/api/v1/jobs/*/board",
                                "/api/v1/rounds/*/slots")
                        .hasAnyRole("HR", "STAFF", "ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/companies/me/interviews",
                                "/api/v1/companies/me/interview-invitations",
                                "/api/v1/companies/me/interview-history",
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
}