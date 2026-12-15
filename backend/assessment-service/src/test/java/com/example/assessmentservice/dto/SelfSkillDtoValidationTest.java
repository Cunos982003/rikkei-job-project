package com.example.assessmentservice.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SelfSkillDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @ParameterizedTest
    @ValueSource(ints = {-100, -1, 101, 999})
    void rejectsOutOfRangeScores(int invalidScore) {
        SelfSkillDto dto = SelfSkillDto.builder()
                .skillId(UUID.randomUUID())
                .selfScore(invalidScore)
                .build();

        Set<ConstraintViolation<SelfSkillDto>> violations = validator.validate(dto);

        assertThat(violations).isNotEmpty();
        assertThat(violations)
                .extracting(ConstraintViolation::getMessage)
                .contains("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 50, 100})
    void acceptsBoundaryScores(int validScore) {
        SelfSkillDto dto = SelfSkillDto.builder()
                .skillId(UUID.randomUUID())
                .selfScore(validScore)
                .build();

        Set<ConstraintViolation<SelfSkillDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @Test
    void rejectsNullSkillIdOrNullScore() {
        SelfSkillDto dto = SelfSkillDto.builder().skillId(null).selfScore(null).build();

        Set<ConstraintViolation<SelfSkillDto>> violations = validator.validate(dto);

        assertThat(violations).hasSize(2);
    }
}
