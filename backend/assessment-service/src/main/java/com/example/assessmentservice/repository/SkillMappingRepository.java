package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.SkillMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SkillMappingRepository extends JpaRepository<SkillMapping, UUID> {
    List<SkillMapping> findBySource(String source);
    List<SkillMapping> findBySourceAndSourceCode(String source, String sourceCode);
    List<SkillMapping> findBySkillId(UUID skillId);
    List<SkillMapping> findBySkillIdIn(Collection<UUID> skillIds);
}