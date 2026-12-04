package com.example.assessmentservice.evaluation.controller;

import com.example.assessmentservice.evaluation.entity.Evaluation;
import com.example.assessmentservice.evaluation.service.EvaluationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/evaluations")
public class EvaluationController {

    @Autowired
    private EvaluationService evaluationService;

    // API Tạo nháp
    @PostMapping
    public ResponseEntity<?> createDraft(@RequestBody Map<String, Object> body, @RequestHeader("X-User-Id") UUID mentorId) {
        UUID templateId = UUID.fromString((String) body.get("templateId"));
        UUID userId = UUID.fromString((String) body.get("userId"));
        String context = (String) body.get("context");

        Evaluation eval = evaluationService.createDraft(templateId, userId, mentorId, context);
        return ResponseEntity.ok(Map.of("data", eval));
    }

    // API Cập nhật nháp
    @PutMapping("/{id}")
    public ResponseEntity<?> updateDraft(@PathVariable UUID id, @RequestBody Map<String, Object> body, @RequestHeader("X-User-Id") UUID mentorId) {
        evaluationService.updateDraft(id, mentorId, body);
        return ResponseEntity.ok().build();
    }

    // API Gửi đánh giá
    @PostMapping("/{id}/submit")
    public ResponseEntity<?> submit(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID mentorId) {
        evaluationService.submitEvaluation(id, mentorId);
        return ResponseEntity.ok(Map.of("message", "Gửi đánh giá thành công"));
    }
}