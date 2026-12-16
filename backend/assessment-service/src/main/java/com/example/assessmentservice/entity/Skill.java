package com.example.assessmentservice.entity;

import com.example.assessmentservice.common.domain.SkillId;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "skills")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Skill {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "\"group\"", nullable = false, length = 50)
    private String group;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    public SkillId getSkillId() {
        return SkillId.of(id);
    }
}