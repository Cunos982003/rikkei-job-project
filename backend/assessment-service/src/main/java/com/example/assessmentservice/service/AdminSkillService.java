package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminSkillService {

    private final SkillRepository skillRepository;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final EvaluationCriteriaRepository evaluationCriteriaRepository;
    private final AdminChangeLogService changeLogService;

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

        if (skillRepository.existsByCode(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã kỹ năng đã tồn tại");
        }

        Skill skill = Skill.builder()
                .code(code.trim().toUpperCase())
                .name(name.trim())
                .group(group.trim())
                .active(true)
                .build();

        Skill saved = skillRepository.save(skill);

        changeLogService.logChange("SKILL", saved.getId(), "create", null,
                String.format("code=%s, name=%s, group=%s", code, name, group), adminId);

        return saved;
    }

    @Transactional
    public Skill updateSkill(UUID id, String code, String name, String group, UUID adminId) {
        Skill skill = getSkillById(id);

        String oldCode = skill.getCode();
        String oldName = skill.getName();
        String oldGroup = skill.getGroup();

        validateSkillInput(code, name, group);

        if (!oldCode.equalsIgnoreCase(code) && skillRepository.existsByCode(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã kỹ năng đã tồn tại");
        }

        skill.setCode(code.trim().toUpperCase());
        skill.setName(name.trim());
        skill.setGroup(group.trim());

        Skill saved = skillRepository.save(skill);

        changeLogService.logChange("SKILL", saved.getId(), "update",
                String.format("code=%s, name=%s, group=%s", oldCode, oldName, oldGroup),
                String.format("code=%s, name=%s, group=%s", code, name, group), adminId);

        return saved;
    }

    @Transactional
    public void deactivateSkill(UUID id, UUID adminId) {
        Skill skill = getSkillById(id);

        // Check if skill has evidences or is used in evaluation criteria
        long evidenceCount = skillEvidenceRepository.countBySkillId(id);
        long criteriaCount = evaluationCriteriaRepository.countBySkillId(id);

        if (evidenceCount > 0 || criteriaCount > 0) {
            // Soft delete - just deactivate
            skill.setActive(false);
            skillRepository.save(skill);
            changeLogService.logChange("SKILL", id, "deactivate",
                    "active=true", "active=false", adminId);
        } else {
            // Hard delete if no evidences and no criteria references
            skillRepository.delete(skill);
            changeLogService.logChange("SKILL", id, "delete",
                    String.format("code=%s, name=%s, group=%s", skill.getCode(), skill.getName(), skill.getGroup()),
                    null, adminId);
        }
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