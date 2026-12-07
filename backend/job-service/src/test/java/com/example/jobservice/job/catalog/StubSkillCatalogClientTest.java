package com.example.jobservice.job.catalog;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class StubSkillCatalogClientTest {

    private final StubSkillCatalogClient client = new StubSkillCatalogClient();

    @Test
    void findByIdOrCode_resolvesAllMockIdsToDistinctCanonicalCodes() {
        Map<String, String> expected = Map.ofEntries(
                Map.entry("skl-01", "JAVA_CORE"),
                Map.entry("skl-02", "SPRING_BOOT"),
                Map.entry("skl-03", "SQL"),
                Map.entry("skl-04", "GIT"),
                Map.entry("skl-05", "REST_API"),
                Map.entry("skl-06", "HTML_CSS"),
                Map.entry("skl-07", "JAVASCRIPT"),
                Map.entry("skl-08", "REACT"),
                Map.entry("skl-09", "TYPESCRIPT"),
                Map.entry("skl-10", "DOCKER"),
                Map.entry("skl-11", "ENGLISH"),
                Map.entry("skl-12", "PYTHON"),
                Map.entry("skl-13", "MICROSERVICES"),
                Map.entry("skl-14", "REDIS"),
                Map.entry("skl-15", "APACHE_KAFKA"),
                Map.entry("skl-16", "TESTING"),
                Map.entry("skl-17", "CI_CD"),
                Map.entry("skl-18", "LINUX_BASH"),
                Map.entry("skl-19", "TAILWIND_CSS"),
                Map.entry("skl-20", "TEAMWORK")
        );

        expected.forEach((mockId, expectedCode) -> {
            CatalogSkill resolved = client.findByIdOrCode(mockId).orElseThrow();
            assertThat(resolved.code()).isEqualTo(expectedCode);
            assertThat(client.findByIdOrCode(expectedCode)).contains(resolved);
            assertThat(client.findByIdOrCode(resolved.id())).contains(resolved);
        });
    }
}
