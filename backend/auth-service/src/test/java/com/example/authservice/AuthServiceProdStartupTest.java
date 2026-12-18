package com.example.authservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.authservice.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth-prod-smoke;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "management.opentelemetry.tracing.export.otlp.enabled=false",
        "app.mail.simulate-local=false",
        "app.mail.enabled=true"
})
@ActiveProfiles("prod")
class AuthServiceProdStartupTest {

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("auth-service boots cleanly under prod profile even when VPS still uses shared JWT_SECRET")
    void prodProfileContextLoadsCleanly() {
        assertThat(jwtTokenProvider).isNotNull();
    }
}
