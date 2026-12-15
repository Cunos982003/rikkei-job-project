package com.example.assessmentservice.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SelfSkillDto {
    @NotNull(message = "Mã kỹ năng không được để trống")
    private UUID skillId;

    @NotNull(message = "Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100")
    @Min(value = 0, message = "Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100")
    @Max(value = 100, message = "Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100")
    private Integer selfScore;
}