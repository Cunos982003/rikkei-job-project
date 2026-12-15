package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminEvaluationTemplateService {

    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriteriaRepository criteriaRepository;
    private final SkillRepository skillRepository;
    private final AdminChangeLogService changeLogService;

    @Transactional(readOnly = true)
    public List<EvaluationTemplate> getAllTemplates() {
        return templateRepository.findAllWithCriteriaOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public EvaluationTemplate getTemplateWithCriteria(UUID id) {
        return templateRepository.findWithCriteriaById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu phiếu"));
    }

    @Transactional
    public EvaluationTemplate createTemplate(String name, String description, UUID adminId) {
        if (name == null || name.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu là bắt buộc");
        }
        if (name.trim().length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu không được vượt quá 200 ký tự");
        }

        EvaluationTemplate template = EvaluationTemplate.builder()
                .name(name.trim())
                .description(description != null ? description.trim() : null)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .createdBy(adminId)
                .build();

        EvaluationTemplate saved = templateRepository.save(template);

        changeLogService.logChange("TEMPLATE", saved.getId(), "create", null,
                String.format("name=%s, description=%s", name, description), adminId);

        return saved;
    }

    @Transactional
    public EvaluationTemplate updateTemplate(UUID id, String name, String description, UUID adminId) {
        EvaluationTemplate template = getTemplateWithCriteria(id);

        String oldName = template.getName();
        String oldDescription = template.getDescription();

        if (name == null || name.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu là bắt buộc");
        }
        if (name.trim().length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu không được vượt quá 200 ký tự");
        }

        template.setName(name.trim());
        template.setDescription(description != null ? description.trim() : null);
        template.setUpdatedAt(OffsetDateTime.now());

        EvaluationTemplate saved = templateRepository.save(template);

        changeLogService.logChange("TEMPLATE", saved.getId(), "update",
                String.format("name=%s, description=%s", oldName, oldDescription),
                String.format("name=%s, description=%s", name, description), adminId);

        return saved;
    }

    @Transactional
    public void deleteTemplate(UUID id, UUID adminId) {
        EvaluationTemplate template = getTemplateWithCriteria(id);

        changeLogService.logChange("TEMPLATE", id, "delete",
                String.format("name=%s", template.getName()), null, adminId);

        templateRepository.delete(template);
    }

    @Transactional
    public EvaluationCriteria addCriteria(UUID templateId, UUID skillId, java.math.BigDecimal weight,
                                          Short minScore, Boolean required, UUID adminId) {
        EvaluationTemplate template = getTemplateWithCriteria(templateId);

        Skill skill = skillRepository.findById(skillId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kỹ năng"));

        if (!skill.getActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kỹ năng đã bị vô hiệu hóa");
        }

        if (criteriaRepository.existsByTemplateIdAndSkillId(templateId, skillId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Kỹ năng đã có trong mẫu phiếu này");
        }

        validateCriteriaInput(weight, minScore);

        EvaluationCriteria criteria = EvaluationCriteria.builder()
                .template(template)
                .skill(skill)
                .weight(weight)
                .minScore(minScore)
                .required(required != null ? required : true)
                .createdAt(OffsetDateTime.now())
                .build();

        EvaluationCriteria saved = criteriaRepository.save(criteria);

        changeLogService.logChange("TEMPLATE", templateId, "add_criteria", null,
                String.format("skill=%s, weight=%s, minScore=%s, required=%s",
                        skill.getCode(), weight, minScore, required), adminId);

        return saved;
    }

    @Transactional
    public EvaluationCriteria updateCriteria(UUID templateId, UUID criteriaId, java.math.BigDecimal weight,
                                             Short minScore, Boolean required, UUID adminId) {
        EvaluationCriteria criteria = criteriaRepository.findById(criteriaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tiêu chí"));

        if (!criteria.getTemplate().getId().equals(templateId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí không thuộc mẫu phiếu này");
        }

        java.math.BigDecimal oldWeight = criteria.getWeight();
        Short oldMinScore = criteria.getMinScore();
        Boolean oldRequired = criteria.getRequired();

        validateCriteriaInput(weight, minScore);

        criteria.setWeight(weight);
        criteria.setMinScore(minScore);
        if (required != null) {
            criteria.setRequired(required);
        }

        EvaluationCriteria saved = criteriaRepository.save(criteria);

        changeLogService.logChange("TEMPLATE", templateId, "update_criteria",
                String.format("skill=%s, weight=%s, minScore=%s, required=%s",
                        criteria.getSkill().getCode(), oldWeight, oldMinScore, oldRequired),
                String.format("skill=%s, weight=%s, minScore=%s, required=%s",
                        criteria.getSkill().getCode(), weight, minScore, required), adminId);

        return saved;
    }

    @Transactional
    public void deleteCriteria(UUID templateId, UUID criteriaId, UUID adminId) {
        EvaluationCriteria criteria = criteriaRepository.findById(criteriaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tiêu chí"));

        if (!criteria.getTemplate().getId().equals(templateId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí không thuộc mẫu phiếu này");
        }

        changeLogService.logChange("TEMPLATE", templateId, "delete_criteria",
                String.format("skill=%s, weight=%s, minScore=%s, required=%s",
                        criteria.getSkill().getCode(), criteria.getWeight(), criteria.getMinScore(), criteria.getRequired()),
                null, adminId);

        criteriaRepository.delete(criteria);
    }

    private void validateCriteriaInput(java.math.BigDecimal weight, Short minScore) {
        if (weight == null || weight.compareTo(java.math.BigDecimal.ZERO) <= 0 || weight.compareTo(java.math.BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trọng số phải lớn hơn 0 và không vượt quá 100");
        }
        if (minScore == null || minScore < 0 || minScore > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm tối thiểu phải nằm trong khoảng 0-100");
        }
    }
}