package com.example.assessmentservice.evaluation.service;

import com.example.assessmentservice.evaluation.entity.Evaluation;
import com.example.assessmentservice.evaluation.entity.EvaluationScore;
import com.example.assessmentservice.evaluation.entity.EvaluationScoreId;
import com.example.assessmentservice.evaluation.entity.Notification;
import com.example.assessmentservice.evaluation.repository.EvaluationRepository;
import com.example.assessmentservice.evaluation.repository.NotificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EvaluationService {
    @Autowired private EvaluationRepository evalRepo;
    @Autowired private NotificationRepository notiRepo;

    @Transactional
    public Evaluation createDraft(UUID templateId, UUID candidateId, UUID mentorId, String context) {
        Evaluation eval = new Evaluation();
        eval.setTemplateId(templateId);
        eval.setUserId(candidateId);
        eval.setMentorId(mentorId);
        eval.setContext(context);
        eval.setStatus("DRAFT");
        return evalRepo.save(eval);
    }

    @Transactional
    public void updateDraft(UUID evalId, UUID mentorId, Map<String, Object> body) {
        Evaluation eval = evalRepo.findById(evalId).orElseThrow();
        if (!eval.getMentorId().equals(mentorId)) throw new RuntimeException("Không có quyền");

        eval.setOverallComment((String) body.get("overallComment"));

        // Xử lý lưu điểm (Logic đơn giản hóa)
        if (body.containsKey("scores") && body.get("scores") instanceof List) {
            List<Map<String, Object>> scoresData = (List<Map<String, Object>>) body.get("scores");
            for (Map<String, Object> s : scoresData) {
                UUID criterionId = UUID.fromString((String) s.get("criterionId"));
                Integer score = (Integer) s.get("score");
                String comment = (String) s.get("comment");

                // Tìm hoặc tạo mới EvaluationScore
                EvaluationScoreId scoreId = new EvaluationScoreId(evalId, criterionId);
                // Trong thực tế cần check xem đã có chưa để update, ở đây giả sử dùng saveAll
            }
        }
        evalRepo.save(eval);
    }

    @Transactional
    public void submitEvaluation(UUID evalId, UUID mentorId) {
        Evaluation eval = evalRepo.findById(evalId).orElseThrow();
        if (!eval.getMentorId().equals(mentorId)) throw new RuntimeException("Không có quyền");
        if ("SUBMITTED".equals(eval.getStatus())) throw new RuntimeException("Đã gửi rồi");

        eval.setStatus("SUBMITTED");
        eval.setSubmittedAt(OffsetDateTime.now());
        evalRepo.save(eval);

        // Tạo thông báo
        Notification noti = new Notification();
        noti.setUserId(eval.getUserId());
        noti.setTitle("Bạn có thông báo mới");
        noti.setMessage("Mentor vừa gửi một phiếu đánh giá mới cho bạn.");
        noti.setNotificationType("EVALUATION");
        noti.setReferenceId(eval.getId());
        noti.setIsRead(false);
        notiRepo.save(noti);
    }
}