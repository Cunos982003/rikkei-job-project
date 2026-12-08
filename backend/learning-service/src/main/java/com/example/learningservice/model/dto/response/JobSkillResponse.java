package com.example.learningservice.model.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class JobSkillResponse {
    private String skillId;
    private String skillCode;
    private String skillName;
    private Integer minScore;
    private Boolean required;
    private Boolean isMandatory;

    /**
     * Trả về cờ bắt buộc thống nhất giữa schema của job-service (`required`)
     * và DTO nội bộ/mock test (`isMandatory`), mặc định true nếu cả hai đều null.
     */
    public boolean resolveMandatory() {
        if (isMandatory != null) {
            return isMandatory;
        }
        if (required != null) {
            return required;
        }
        return true;
    }
}

