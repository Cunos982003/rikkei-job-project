package com.example.authservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.authservice.security.JwtTokenProvider;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth-prod-smoke;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "management.endpoint.health.show-details=never",
        "management.opentelemetry.tracing.export.otlp.enabled=false",
        "app.mail.simulate-local=false",
        "app.mail.enabled=true"
})
@ActiveProfiles("prod")
class AuthServiceProdStartupTest {

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setupMockMvc() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    @DisplayName("auth-service boots cleanly under prod profile even when VPS still uses shared JWT_SECRET")
    void prodProfileContextLoadsCleanly() {
        assertThat(jwtTokenProvider).isNotNull();
    }

    @Test
    @DisplayName("AUTH-10: prod profile hardens ddl-auto=validate, h2-console disabled, and restricts actuator endpoints")
    void prodProfileHardensJpaHealthAndActuatorEndpoints() throws Exception {
        List<PropertySource<?>> docs = new YamlPropertySourceLoader()
                .load("application", new FileSystemResource("src/main/resources/application.yaml"));
        PropertySource<?> prodDoc = docs.stream()
                .filter(ps -> "prod".equals(ps.getProperty("spring.config.activate.on-profile")))
                .findFirst()
                .orElseThrow();

        assertThat(String.valueOf(prodDoc.getProperty("spring.jpa.hibernate.ddl-auto"))).contains(":validate");
        assertThat(String.valueOf(prodDoc.getProperty("spring.flyway.validate-on-migrate"))).contains(":true");
        assertThat(prodDoc.getProperty("spring.h2.console.enabled")).isEqualTo(Boolean.FALSE);
        assertThat(prodDoc.getProperty("management.endpoint.health.show-details")).isEqualTo("never");

        MvcResult healthResult = mockMvc.perform(get("/actuator/health")).andReturn();
        assertThat(healthResult.getResponse().getStatus()).isNotIn(401, 403);
        assertThat(healthResult.getResponse().getContentAsString())
                .doesNotContain("\"details\"")
                .doesNotContain("\"components\"");

        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/beans")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/h2-console/")).andExpect(status().isUnauthorized());
    }
}
