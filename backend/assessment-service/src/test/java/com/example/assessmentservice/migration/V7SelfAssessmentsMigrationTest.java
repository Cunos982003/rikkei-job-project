package com.example.assessmentservice.migration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class V7SelfAssessmentsMigrationTest {

    private JdbcTemplate jdbc;
    private UUID templateId;
    private UUID skillId;

    @BeforeEach
    void setUp() throws Exception {
        String dbName = "v7_dg02_test_" + UUID.randomUUID().toString().replace("-", "");
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        jdbc = new JdbcTemplate(ds);

        jdbc.execute("""
                CREATE TABLE evaluation_templates (
                    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
                    name VARCHAR(200) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE skills (
                    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
                    code VARCHAR(50) NOT NULL UNIQUE,
                    name VARCHAR(100) NOT NULL
                )
                """);

        templateId = UUID.randomUUID();
        skillId = UUID.randomUUID();
        jdbc.update("INSERT INTO evaluation_templates (id, name) VALUES (?, ?)", templateId, "Java Backend – Thực tập");
        jdbc.update("INSERT INTO skills (id, code, name) VALUES (?, ?, ?)", skillId, "JAVA", "Java");

        ClassPathResource migration = new ClassPathResource("db/migration/V7__self_assessments_dg02.sql");
        try (Connection conn = ds.getConnection()) {
            ScriptUtils.executeSqlScript(conn, migration);
        }
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("SHUTDOWN");
    }

    @Test
    void insertsValidSelfAssessmentAndScores_andCascadesDelete() {
        UUID assessmentId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        jdbc.update(
                "INSERT INTO self_assessments (id, user_id, template_id, submitted_at) VALUES (?, ?, ?, ?)",
                assessmentId, userId, templateId, Timestamp.from(Instant.now())
        );
        jdbc.update(
                "INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
                assessmentId, skillId, 85, "Tự tin phần OOP và Spring"
        );

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM self_assessment_scores WHERE assessment_id = ?",
                Integer.class,
                assessmentId
        );
        assertThat(count).isEqualTo(1);

        jdbc.update("DELETE FROM self_assessments WHERE id = ?", assessmentId);

        Integer remainingAfterCascade = jdbc.queryForObject(
                "SELECT COUNT(*) FROM self_assessment_scores WHERE assessment_id = ?",
                Integer.class,
                assessmentId
        );
        assertThat(remainingAfterCascade).isZero();
    }

    @Test
    void rejectsOutOfRangeScores() {
        UUID assessmentId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO self_assessments (id, user_id, template_id) VALUES (?, ?, ?)",
                assessmentId, UUID.randomUUID(), templateId
        );

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
                assessmentId, skillId, -1, null
        )).isInstanceOf(Exception.class);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
                assessmentId, skillId, 101, null
        )).isInstanceOf(Exception.class);
    }

    @Test
    void rejectsDuplicateSkillWithinSameAssessment_andInvalidForeignKeys() {
        UUID assessmentId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO self_assessments (id, user_id, template_id) VALUES (?, ?, ?)",
                assessmentId, UUID.randomUUID(), templateId
        );
        jdbc.update(
                "INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
                assessmentId, skillId, 70, "Lần 1"
        );

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
                assessmentId, skillId, 80, "Trùng skillId"
        )).isInstanceOf(Exception.class);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO self_assessments (id, user_id, template_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()
        )).isInstanceOf(Exception.class);
    }
}
