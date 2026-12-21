package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminSkillService {

    private final SkillRepository skillRepository;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final EvaluationCriteriaRepository evaluationCriteriaRepository;
    private final AdminChangeLogService changeLogService;

    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Skill> getAllSkills(boolean includeInactive) {
        if (includeInactive) {
            return skillRepository.findAll();
        }
        return skillRepository.findByActiveTrue();
    }

    public Skill getSkillById(UUID id) {
        return skillRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kỹ năng"));
    }

    @Transactional
    public Skill createSkill(String code, String name, String group, UUID adminId) {
        validateSkillInput(code, name, group);

        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        String trimmedName = name.trim();
        String trimmedGroup = group.trim();

        if (skillRepository.existsByCodeIgnoreCase(normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã kỹ năng đã tồn tại");
        }

        Skill skill = Skill.builder()
                .code(normalizedCode)
                .name(trimmedName)
                .group(trimmedGroup)
                .active(true)
                .build();

        Skill saved = skillRepository.save(skill);

        changeLogService.logChange("SKILL", saved.getId(), "create", null,
                String.format("code=%s, name=%s, group=%s", normalizedCode, trimmedName, trimmedGroup), adminId);

        return saved;
    }

    @Transactional
    public Skill updateSkill(UUID id, String code, String name, String group, UUID adminId) {
        Skill skill = getSkillById(id);

        String oldCode = skill.getCode();
        String oldName = skill.getName();
        String oldGroup = skill.getGroup();

        validateSkillInput(code, name, group);

        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        String trimmedName = name.trim();
        String trimmedGroup = group.trim();

        if (!oldCode.equalsIgnoreCase(normalizedCode) && skillRepository.existsByCodeIgnoreCase(normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã kỹ năng đã tồn tại");
        }

        skill.setCode(normalizedCode);
        skill.setName(trimmedName);
        skill.setGroup(trimmedGroup);

        Skill saved = skillRepository.save(skill);

        changeLogService.logChange("SKILL", saved.getId(), "update",
                String.format("code=%s, name=%s, group=%s", oldCode, oldName, oldGroup),
                String.format("code=%s, name=%s, group=%s", normalizedCode, trimmedName, trimmedGroup), adminId);

        return saved;
    }

    @Transactional
    public void deactivateSkill(UUID id, UUID adminId) {
        Skill skill = getSkillById(id);

        // Check all FK tables referencing skills before deciding soft-deactivate vs hard-delete
        long evidenceCount = skillEvidenceRepository.countBySkillId(id);
        long criteriaCount = evaluationCriteriaRepository.countBySkillId(id);
        boolean referencedElsewhere = isSkillReferencedInOtherTables(id);

        if (evidenceCount > 0 || criteriaCount > 0 || referencedElsewhere) {
            // Soft delete - just deactivate
            skill.setActive(false);
            skillRepository.save(skill);
            changeLogService.logChange("SKILL", id, "deactivate",
                    "active=true", "active=false", adminId);
        } else {
            // Hard delete only when no FK references exist
            skillRepository.delete(skill);
            changeLogService.logChange("SKILL", id, "delete",
                    String.format("code=%s, name=%s, group=%s", skill.getCode(), skill.getName(), skill.getGroup()),
                    null, adminId);
        }
    }

    private boolean isSkillReferencedInOtherTables(UUID skillId) {
        if (jdbcTemplate == null || skillId == null) {
            return false;
        }
        Boolean referenced = jdbcTemplate.queryForObject(
                """
                SELECT CASE WHEN
                    EXISTS (SELECT 1 FROM skill_scores WHERE skill_id = ?)
                    OR EXISTS (SELECT 1 FROM skill_mappings WHERE skill_id = ?)
                    OR EXISTS (SELECT 1 FROM score_adjustments WHERE skill_id = ?)
                    OR EXISTS (SELECT 1 FROM badge_rules WHERE skill_id = ?)
                    OR EXISTS (SELECT 1 FROM self_assessment_scores WHERE skill_id = ?)
                    OR EXISTS (SELECT 1 FROM evaluation_jd_skill_scores WHERE skill_id = ?)
                THEN TRUE ELSE FALSE END
                """,
                Boolean.class,
                skillId, skillId, skillId, skillId, skillId, skillId
        );
        return Boolean.TRUE.equals(referenced);
    }

    private void validateSkillInput(String code, String name, String group) {
        if (code == null || code.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã kỹ năng là bắt buộc");
        }
        if (code.trim().length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã kỹ năng không được vượt quá 50 ký tự");
        }
        if (name == null || name.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên kỹ năng là bắt buộc");
        }
        if (name.trim().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên kỹ năng không được vượt quá 100 ký tự");
        }
        if (group == null || group.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nhóm kỹ năng là bắt buộc");
        }
        if (group.trim().length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nhóm kỹ năng không được vượt quá 50 ký tự");
        }
    }
}