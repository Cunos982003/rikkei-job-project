package com.example.assessmentservice.evaluation.service;

import com.example.assessmentservice.evaluation.entity.Evaluation;
import com.example.assessmentservice.evaluation.entity.Notification;
import com.example.assessmentservice.evaluation.repository.EvaluationRepository;
import com.example.assessmentservice.evaluation.repository.NotificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class EvaluationService {
    @Autowired private EvaluationRepository evalRepo;
    @Autowired private NotificationRepository notiRepo;

    @Transactional
    public void submitEvaluation(UUID evaluationId, UUID mentorId) {
        Evaluation eval = evalRepo.findById(evaluationId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy phiếu đánh giá"));

        if (!eval.getMentorId().equals(mentorId)) {
            throw new RuntimeException("Bạn không có quyền gửi phiếu này");
        }

        // 1. Cập nhật trạng thái
        eval.setStatus("SUBMITTED");
        eval.setSubmittedAt(OffsetDateTime.now());
        evalRepo.save(eval);

        // 2. Tạo thông báo cho Candidate
        Notification noti = new Notification();
        noti.setUserId(eval.getUserId());
        noti.setTitle("Bạn có thông báo mới");
        noti.setMessage("Mentor vừa gửi một phiếu đánh giá mới cho bạn. Hãy bấm vào xem chi tiết.");
        noti.setNotificationType("EVALUATION");
        noti.setReferenceId(eval.getId());
        noti.setIsRead(false);
        notiRepo.save(noti);
    }
}