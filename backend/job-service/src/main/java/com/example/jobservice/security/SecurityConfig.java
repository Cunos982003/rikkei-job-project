package com.example.jobservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.springframework.util.StringUtils;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

        private final JwtAuthenticationFilter jwtAuthenticationFilter;

        public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
                this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        }

        @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
                http
                                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                                .csrf(AbstractHttpConfigurer::disable)

                                // Cho phép H2 Console hiển thị iframe
                                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))

                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))

                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                                                .requestMatchers("/actuator/prometheus")
                                                .access((authenticationSupplier, context) -> {
                                                        boolean directInternalIp = !StringUtils.hasText(
                                                                        context.getRequest().getHeader("X-Forwarded-For"))
                                                                        && isInternalNetworkIp(context.getRequest().getRemoteAddr());
                                                        boolean isAdmin = authenticationSupplier.get() != null
                                                                        && authenticationSupplier.get().isAuthenticated()
                                                                        && authenticationSupplier.get().getAuthorities().stream()
                                                                                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                                                        return new AuthorizationDecision(directInternalIp || isAdmin);
                                                })
                                                .requestMatchers("/actuator/**").hasRole("ADMIN")
                                                .requestMatchers("/api/v1/auth/**", "/v3/api-docs/**", "/swagger-ui/**",
                                                                "/swagger-ui.html", "/uploads/**", "/h2-console/**", "/error")
                                                .permitAll()
                                                .requestMatchers(org.springframework.http.HttpMethod.POST,
                                                                "/api/v1/jobs/internal/match-scores/mark-stale/*",
                                                                "/jobs/internal/match-scores/mark-stale/*",
                                                                "/api/v1/jobs/internal/*/close",
                                                                "/jobs/internal/*/close",
                                                                "/api/v1/jobs/internal/*/execute-complaint-action",
                                                                "/jobs/internal/*/execute-complaint-action",
                                                                "/api/v1/jobs/internal/complaints/*/compensate",
                                                                "/jobs/internal/complaints/*/compensate",
                                                                "/api/v1/jobs/internal/ioc-enrollments/release",
                                                                "/jobs/internal/ioc-enrollments/release",
                                                                "/api/v1/jobs/internal/companies/*/lock",
                                                                "/jobs/internal/companies/*/lock",
                                                                "/api/v1/jobs/internal/companies/names",
                                                                "/jobs/internal/companies/names",
                                                                "/api/v1/jobs/internal/statuses",
                                                                "/jobs/internal/statuses")
                                                .permitAll()
                                                .requestMatchers(org.springframework.http.HttpMethod.DELETE,
                                                                "/api/v1/jobs/internal/*/erasure",
                                                                "/jobs/internal/*/erasure")
                                                .permitAll()
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/api/v1/jobs/internal/*",
                                                                "/jobs/internal/*",
                                                                "/api/v1/jobs/internal/*/match/*",
                                                                "/jobs/internal/*/match/*",
                                                                "/api/v1/jobs/internal/companies/*/status",
                                                                "/jobs/internal/companies/*/status",
                                                                "/api/v1/jobs/internal/admin-stats",
                                                                "/api/v1/jobs/internal/internship-demands",
                                                                "/jobs/internal/internship-demands",
                                                                "/api/v1/jobs/internal/mentor/*/enrolled-candidates",
                                                                "/api/v1/jobs/internal/candidates/*/jds",
                                                                "/api/v1/jobs/internal/*/skills-detail",
                                                                "/api/v1/jobs/internal/*/enrollment-context/*",
                                                                "/internal/job-views/stats",
                                                                "/api/v1/jobs/internal/job-views/stats")
                                                .permitAll()
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/api/v1/companies/me/jobs/summary")
                                                .hasRole("HR")
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/api/v1/jobs/me/invitations")
                                                .hasRole("CANDIDATE")
                                                .requestMatchers(org.springframework.http.HttpMethod.POST,
                                                                "/api/v1/jobs/me/invitations/*/decline")
                                                .hasRole("CANDIDATE")
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/api/v1/jobs/*/candidates",
                                                                "/api/v1/jobs/*/shortlist",
                                                                "/api/v1/jobs/*/invitations")
                                                .hasRole("HR")
                                                .requestMatchers(org.springframework.http.HttpMethod.POST,
                                                                "/api/v1/jobs/*/shortlist/*",
                                                                "/api/v1/jobs/*/invitations/*")
                                                .hasRole("HR")
                                                .requestMatchers(org.springframework.http.HttpMethod.DELETE,
                                                                "/api/v1/jobs/*/shortlist/*")
                                                .hasRole("HR")
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/api/v1/jobs/*/enrolled-interns",
                                                                "/jobs/*/enrolled-interns")
                                                .hasAnyRole("HR", "MENTOR", "STAFF", "ADMIN")
                                                .requestMatchers(org.springframework.http.HttpMethod.GET,
                                                                "/jobs", "/jobs/**", "/api/v1/jobs", "/api/v1/jobs/**")
                                                .permitAll()
                                                .requestMatchers("/staff/**", "/api/v1/staff/**")
                                                .hasAnyRole("STAFF", "ADMIN")
                                                .requestMatchers("/companies/me", "/companies/me/**",
                                                                "/api/v1/companies/me", "/api/v1/companies/me/**")
                                                .hasRole("HR")
                                                .requestMatchers("/companies/**", "/api/v1/companies/**")
                                                .authenticated()
                                                .requestMatchers("/jobs/**", "/api/v1/jobs/**")
                                                .authenticated()
                                                .anyRequest().authenticated())

                                .addFilterBefore(
                                                jwtAuthenticationFilter,
                                                UsernamePasswordAuthenticationFilter.class);

                return http.build();
        }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(
                    "User details service not implemented in job-service. Use auth-service for authentication.");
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