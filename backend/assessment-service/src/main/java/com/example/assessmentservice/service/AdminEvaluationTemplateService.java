package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationScoreRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SelfAssessmentRepository;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
public class AdminEvaluationTemplateService {

    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriteriaRepository criteriaRepository;
    private final SkillRepository skillRepository;
    private final AdminChangeLogService changeLogService;

    @Autowired(required = false)
    private EvaluationRepository evaluationRepository;

    @Autowired(required = false)
    private EvaluationScoreRepository scoreRepository;

    @Autowired(required = false)
    private SelfAssessmentRepository selfAssessmentRepository;

    @Autowired(required = false)
    private AssessmentNotificationClient notificationClient;

    @Autowired(required = false)
    private AuthClient authClient;

    @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
    private String internalServiceToken = "";

    @Transactional(readOnly = true)
    public List<EvaluationTemplate> getAllTemplates() {
        return getAllTemplates(null, false);
    }

    @Transactional(readOnly = true)
    public List<EvaluationTemplate> getAllTemplates(String batchId, boolean globalOnly) {
        List<EvaluationTemplate> all = templateRepository.findAllWithCriteriaOrderByNameAsc();
        if (globalOnly) {
            return all.stream()
                    .filter(t -> t.getBatchId() == null || t.getBatchId().isBlank())
                    .toList();
        }
        if (batchId != null && !batchId.isBlank()) {
            String target = batchId.trim();
            return all.stream()
                    .filter(t -> t.getBatchId() != null && target.equalsIgnoreCase(t.getBatchId().trim()))
                    .toList();
        }
        return all;
    }

    @Transactional(readOnly = true)
    public EvaluationTemplate getTemplateWithCriteria(UUID id) {
        return templateRepository.findWithCriteriaById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu phiếu"));
    }

    @Transactional
    public EvaluationTemplate createTemplate(String name, String description, UUID actorId) {
        return createTemplate(name, description, null, "INTERNSHIP", true, actorId);
    }

    @Transactional
    public EvaluationTemplate createTemplate(
            String name,
            String description,
            String position,
            String context,
            Boolean active,
            UUID actorId) {
        return createTemplate(name, description, position, context, null, null, active, actorId);
    }

    @Transactional
    public EvaluationTemplate createTemplate(
            String name,
            String description,
            String position,
            String context,
            String batchId,
            String batchName,
            Boolean active,
            UUID actorId) {
        String cleanName = validateAndTrimName(name);
        String cleanContext = normalizeContext(context);
        String cleanPosition = normalizeOptional(position, 120);
        String cleanDesc = normalizeOptional(description, 2000);
        String cleanBatchId = "INTERVIEW".equals(cleanContext) ? null : normalizeOptional(batchId, 100);
        String cleanBatchName = cleanBatchId == null ? null : normalizeOptional(batchName, 200);
        // A newly created template has 0 criteria, so it must start inactive until criteria are added
        boolean isActive = false;

        OffsetDateTime now = OffsetDateTime.now();
        EvaluationTemplate template = EvaluationTemplate.builder()
                .name(cleanName)
                .description(cleanDesc)
                .position(cleanPosition)
                .context(cleanContext)
                .batchId(cleanBatchId)
                .batchName(cleanBatchName)
                .active(isActive)
                .createdAt(now)
                .updatedAt(now)
                .createdBy(actorId)
                .build();

        EvaluationTemplate saved = templateRepository.save(template);

        changeLogService.logChange("TEMPLATE", saved.getId(), "create", null,
                String.format("name=%s, context=%s, batchId=%s, position=%s, active=%s",
                        cleanName, cleanContext, cleanBatchId, cleanPosition, isActive),
                actorId);

        return saved;
    }

    @Transactional
    public EvaluationTemplate updateTemplate(UUID id, String name, String description, UUID actorId) {
        EvaluationTemplate current = getTemplateWithCriteria(id);
        return updateTemplate(id, name, description, current.getPosition(), current.getContext(),
                current.getBatchId(), current.getBatchName(), current.getActive(), actorId);
    }

    @Transactional
    public EvaluationTemplate updateTemplate(
            UUID id,
            String name,
            String description,
            String position,
            String context,
            Boolean active,
            UUID actorId) {
        EvaluationTemplate current = getTemplateWithCriteria(id);
        return updateTemplate(id, name, description, position, context,
                current.getBatchId(), current.getBatchName(), active, actorId);
    }

    @Transactional
    public EvaluationTemplate updateTemplate(
            UUID id,
            String name,
            String description,
            String position,
            String context,
            String batchId,
            String batchName,
            Boolean active,
            UUID actorId) {
        EvaluationTemplate template = getTemplateWithCriteria(id);

        String oldSnapshot = String.format("name=%s, context=%s, batchId=%s, position=%s, active=%s, description=%s",
                template.getName(), template.getContext(), template.getBatchId(), template.getPosition(), template.getActive(), template.getDescription());

        String cleanName = validateAndTrimName(name);
        String cleanContext = context != null && !context.isBlank()
                ? normalizeContext(context)
                : template.getContext();
        String cleanPosition = normalizeOptional(position, 120);
        String cleanDesc = normalizeOptional(description, 2000);
        String cleanBatchId = "INTERVIEW".equals(cleanContext)
                ? null
                : (batchId != null ? normalizeOptional(batchId, 100) : template.getBatchId());
        String cleanBatchName = cleanBatchId == null
                ? null
                : (batchName != null ? normalizeOptional(batchName, 200) : template.getBatchName());
        boolean nextActive = active != null ? active : Boolean.TRUE.equals(template.getActive());

        if (nextActive && !Boolean.TRUE.equals(template.getActive())
                && (template.getCriteria() == null || template.getCriteria().isEmpty())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mẫu đánh giá phải có ít nhất 1 tiêu chí trước khi bật trạng thái hoạt động");
        }

        boolean prevActive = Boolean.TRUE.equals(template.getActive());
        template.setName(cleanName);
        template.setDescription(cleanDesc);
        template.setPosition(cleanPosition);
        template.setContext(cleanContext);
        template.setBatchId(cleanBatchId);
        template.setBatchName(cleanBatchName);
        template.setActive(nextActive);
        template.setUpdatedAt(OffsetDateTime.now());

        EvaluationTemplate saved = templateRepository.save(template);

        String newSnapshot = String.format("name=%s, context=%s, batchId=%s, position=%s, active=%s, description=%s",
                cleanName, cleanContext, cleanBatchId, cleanPosition, nextActive, cleanDesc);
        changeLogService.logChange("TEMPLATE", saved.getId(), "update", oldSnapshot, newSnapshot, actorId);

        if (cleanBatchId != null && prevActive != nextActive) {
            String batchLabel = cleanBatchName != null && !cleanBatchName.isBlank() ? cleanBatchName : cleanBatchId;
            String title = nextActive
                    ? "Mẫu đánh giá đợt thực tập đã được kích hoạt"
                    : "Mẫu đánh giá đợt thực tập đã tạm tắt";
            String body = String.format(
                    "Mẫu đánh giá \"%s\" của đợt %s vừa được %s.",
                    saved.getName(),
                    batchLabel,
                    nextActive ? "kích hoạt để sử dụng chấm điểm" : "tạm tắt trạng thái hoạt động");
            notifyMentorsBatchTemplateChanged(saved, actorId, title, body, nextActive ? "TEMPLATE_ACTIVATED" : "TEMPLATE_DEACTIVATED");
        }

        return saved;
    }

    @Transactional
    public EvaluationTemplate cloneTemplateToBatch(
            UUID sourceTemplateId,
            String targetBatchId,
            String targetBatchName,
            String customName,
            UUID actorId) {
        String cleanBatchId = normalizeOptional(targetBatchId, 100);
        if (cleanBatchId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn đợt thực tập đích để sao chép mẫu");
        }
        EvaluationTemplate source = getTemplateWithCriteria(sourceTemplateId);
        String cleanBatchName = normalizeOptional(targetBatchName, 200);
        String clonedName = (customName != null && !customName.isBlank())
                ? validateAndTrimName(customName)
                : validateAndTrimName(source.getName());

        OffsetDateTime now = OffsetDateTime.now();
        EvaluationTemplate cloned = EvaluationTemplate.builder()
                .name(clonedName)
                .description(source.getDescription())
                .position(source.getPosition())
                .context("INTERNSHIP")
                .batchId(cleanBatchId)
                .batchName(cleanBatchName)
                .active(source.getCriteria() != null && !source.getCriteria().isEmpty())
                .createdAt(now)
                .updatedAt(now)
                .createdBy(actorId)
                .build();
        EvaluationTemplate saved = templateRepository.save(cloned);

        if (source.getCriteria() != null) {
            for (EvaluationCriteria c : source.getCriteria()) {
                if (c == null || c.getSkill() == null) continue;
                EvaluationCriteria copied = EvaluationCriteria.builder()
                        .template(saved)
                        .skill(c.getSkill())
                        .category(c.getCategory())
                        .description(c.getDescription())
                        .weight(c.getWeight())
                        .minScore(c.getMinScore())
                        .required(c.getRequired())
                        .createdAt(now)
                        .build();
                criteriaRepository.save(copied);
                saved.getCriteria().add(copied);
            }
        }

        changeLogService.logChange("TEMPLATE", saved.getId(), "clone_to_batch",
                String.format("sourceId=%s", sourceTemplateId),
                String.format("name=%s, batchId=%s, criteriaCount=%d",
                        clonedName, cleanBatchId, saved.getCriteria().size()),
                actorId);

        String batchLabel = cleanBatchName != null && !cleanBatchName.isBlank() ? cleanBatchName : cleanBatchId;
        notifyMentorsBatchTemplateChanged(
                saved,
                actorId,
                "Có mẫu đánh giá mới cho đợt thực tập",
                String.format("Mẫu đánh giá \"%s\" (%d tiêu chí) vừa được nhân bản cho đợt %s.",
                        clonedName, saved.getCriteria().size(), batchLabel),
                "TEMPLATE_CLONED");

        return saved;
    }

    private void notifyMentorsBatchTemplateChanged(
            EvaluationTemplate template,
            UUID actorId,
            String title,
            String body,
            String kind) {
        if (notificationClient == null || authClient == null || template == null) {
            return;
        }
        UUID templateId = template.getId();
        String batchId = template.getBatchId();
        long minuteBucket = Instant.now().getEpochSecond() / 60L;
        Runnable dispatch = () -> CompletableFuture.runAsync(() -> {
            List<UUID> mentorIds = authClient.listActiveMentorIds(internalServiceToken);
            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("kind", kind);
            if (templateId != null) {
                meta.put("templateId", templateId.toString());
            }
            if (batchId != null && !batchId.isBlank()) {
                meta.put("batchId", batchId);
            }
            for (UUID mentorId : mentorIds) {
                if (mentorId == null || mentorId.equals(actorId)) {
                    continue;
                }
                notificationClient.sendNotification(
                        mentorId,
                        "MENTOR",
                        "INTERNSHIP_PLACEMENT",
                        title,
                        body,
                        "/mentor/evaluations",
                        meta,
                        "eval-template:" + kind + ":" + templateId + ":" + mentorId + ":" + minuteBucket);
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }
    }

    @Transactional
    public EvaluationTemplate setTemplateActive(UUID id, boolean active, UUID actorId) {
        EvaluationTemplate template = getTemplateWithCriteria(id);
        if (active && (template.getCriteria() == null || template.getCriteria().isEmpty())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mẫu đánh giá phải có ít nhất 1 tiêu chí trước khi bật trạng thái hoạt động");
        }
        boolean oldActive = Boolean.TRUE.equals(template.getActive());
        template.setActive(active);
        template.setUpdatedAt(OffsetDateTime.now());
        EvaluationTemplate saved = templateRepository.save(template);

        changeLogService.logChange("TEMPLATE", saved.getId(), "toggle_active",
                String.valueOf(oldActive), String.valueOf(active), actorId);
        return saved;
    }

    @Transactional
    public void deleteTemplate(UUID id, UUID actorId) {
        deleteTemplate(id, actorId, true);
    }

    @Transactional
    public void deleteTemplate(UUID id, UUID actorId, boolean isAdmin) {
        EvaluationTemplate template = getTemplateWithCriteria(id);

        if (!isAdmin) {
            if (template.getCreatedBy() == null || !actorId.equals(template.getCreatedBy())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Staff chỉ được xóa mẫu đánh giá do chính mình tạo; không thể xóa mẫu hệ thống chuẩn");
            }
        }

        if (evaluationRepository != null && evaluationRepository.existsByTemplateId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Mẫu phiếu này đã được sử dụng trong phiếu đánh giá nên không thể xóa. Vui lòng tắt trạng thái hoạt động thay thế.");
        }
        if (selfAssessmentRepository != null && selfAssessmentRepository.existsByTemplateId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Mẫu phiếu này đã được sử dụng trong phiếu tự đánh giá nên không thể xóa. Vui lòng tắt trạng thái hoạt động thay thế.");
        }

        changeLogService.logChange("TEMPLATE", id, "delete",
                String.format("name=%s", template.getName()), null, actorId);

        templateRepository.delete(template);
    }

    @Transactional
    public EvaluationCriteria addCriteria(UUID templateId, UUID skillId, BigDecimal weight,
                                          Short minScore, Boolean required, UUID actorId) {
        return addCriteria(templateId, skillId, null, null, weight, minScore, required, actorId);
    }

    @Transactional
    public EvaluationCriteria addCriteria(
            UUID templateId,
            UUID skillId,
            String category,
            String description,
            BigDecimal weight,
            Short minScore,
            Boolean required,
            UUID actorId) {
        EvaluationTemplate template = getTemplateWithCriteria(templateId);

        Skill skill = skillRepository.findById(skillId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kỹ năng"));

        if (!Boolean.TRUE.equals(skill.getActive())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kỹ năng đã bị vô hiệu hóa");
        }

        if (criteriaRepository.existsByTemplateIdAndSkillId(templateId, skillId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Kỹ năng đã có trong mẫu phiếu này");
        }

        validateCriteriaInput(weight, minScore);

        String resolvedCategory = (category != null && !category.isBlank())
                ? normalizeOptional(category, 80)
                : inferCategoryFromGroup(skill.getGroup());
        String cleanDesc = normalizeOptional(description, 1000);

        EvaluationCriteria criteria = EvaluationCriteria.builder()
                .template(template)
                .skill(skill)
                .category(resolvedCategory)
                .description(cleanDesc)
                .weight(weight)
                .minScore(minScore)
                .required(required != null ? required : true)
                .createdAt(OffsetDateTime.now())
                .build();

        EvaluationCriteria saved = criteriaRepository.save(criteria);
        template.setUpdatedAt(OffsetDateTime.now());
        templateRepository.save(template);

        changeLogService.logChange("TEMPLATE", templateId, "add_criteria", null,
                String.format("skill=%s, category=%s, weight=%s, minScore=%s, required=%s",
                        skill.getCode(), resolvedCategory, weight, minScore, saved.getRequired()),
                actorId);

        return saved;
    }

    @Transactional
    public EvaluationCriteria updateCriteria(UUID templateId, UUID criteriaId, BigDecimal weight,
                                             Short minScore, Boolean required, UUID actorId) {
        EvaluationCriteria current = criteriaRepository.findById(criteriaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tiêu chí"));
        return updateCriteria(templateId, criteriaId, current.getCategory(), current.getDescription(), weight, minScore, required, actorId);
    }

    @Transactional
    public EvaluationCriteria updateCriteria(
            UUID templateId,
            UUID criteriaId,
            String category,
            String description,
            BigDecimal weight,
            Short minScore,
            Boolean required,
            UUID actorId) {
        EvaluationCriteria criteria = criteriaRepository.findById(criteriaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tiêu chí"));

        if (!criteria.getTemplate().getId().equals(templateId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí không thuộc mẫu phiếu này");
        }

        String oldSnapshot = String.format("skill=%s, category=%s, weight=%s, minScore=%s, required=%s",
                criteria.getSkill().getCode(), criteria.getCategory(), criteria.getWeight(), criteria.getMinScore(), criteria.getRequired());

        validateCriteriaInput(weight, minScore);

        if (category != null && !category.isBlank()) {
            criteria.setCategory(normalizeOptional(category, 80));
        }
        if (description != null) {
            criteria.setDescription(normalizeOptional(description, 1000));
        }
        criteria.setWeight(weight);
        criteria.setMinScore(minScore);
        if (required != null) {
            criteria.setRequired(required);
        }

        EvaluationCriteria saved = criteriaRepository.save(criteria);

        String newSnapshot = String.format("skill=%s, category=%s, weight=%s, minScore=%s, required=%s",
                criteria.getSkill().getCode(), saved.getCategory(), saved.getWeight(), saved.getMinScore(), saved.getRequired());
        changeLogService.logChange("TEMPLATE", templateId, "update_criteria", oldSnapshot, newSnapshot, actorId);

        return saved;
    }

    @Transactional
    public void deleteCriteria(UUID templateId, UUID criteriaId, UUID actorId) {
        EvaluationCriteria criteria = criteriaRepository.findById(criteriaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tiêu chí"));

        if (!criteria.getTemplate().getId().equals(templateId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí không thuộc mẫu phiếu này");
        }

        if (scoreRepository != null && scoreRepository.existsByCriterionId(criteriaId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tiêu chí này đã được chấm điểm trong phiếu đánh giá nên không thể xóa");
        }

        EvaluationTemplate template = criteria.getTemplate();
        if (template != null && Boolean.TRUE.equals(template.getActive())
                && criteriaRepository.countByTemplateId(templateId) <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Không thể xóa tiêu chí cuối cùng của mẫu đánh giá đang hoạt động. Vui lòng tạm tắt mẫu trước khi xóa.");
        }

        changeLogService.logChange("TEMPLATE", templateId, "delete_criteria",
                String.format("skill=%s, category=%s, weight=%s, minScore=%s, required=%s",
                        criteria.getSkill().getCode(), criteria.getCategory(), criteria.getWeight(), criteria.getMinScore(), criteria.getRequired()),
                null, actorId);

        criteriaRepository.delete(criteria);
    }

    private String validateAndTrimName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu là bắt buộc");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu không được vượt quá 200 ký tự");
        }
        return trimmed;
    }

    private String normalizeContext(String context) {
        if (context == null || context.isBlank()) {
            return "INTERNSHIP";
        }
        String upper = context.trim().toUpperCase(Locale.ROOT);
        if (!"INTERNSHIP".equals(upper) && !"INTERVIEW".equals(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bối cảnh chỉ chấp nhận INTERNSHIP hoặc INTERVIEW");
        }
        return upper;
    }

    private String normalizeOptional(String value, int maxLen) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    private void validateCriteriaInput(BigDecimal weight, Short minScore) {
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0 || weight.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trọng số phải lớn hơn 0 và không vượt quá 100");
        }
        if (minScore == null || minScore < 0 || minScore > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm tối thiểu phải nằm trong khoảng 0-100");
        }
    }

    private static String inferCategoryFromGroup(String group) {
        if (group == null || group.isBlank()) {
            return "Kiến thức chuyên môn";
        }
        String upper = group.trim().toUpperCase(Locale.ROOT);
        if (upper.contains("SOFT")) return "Kỹ năng mềm";
        if (upper.contains("ATTITUDE")) return "Thái độ làm việc";
        if (upper.contains("TOOL") || upper.contains("QUALITY") || upper.contains("PRACTICAL")) return "Kỹ năng thực hành";
        return "Kiến thức chuyên môn";
    }
}
