package com.example.assessmentservice.evaluation.controller;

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

    @PostMapping("/{id}/submit")
    public ResponseEntity<?> submit(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") UUID mentorId) {
        evaluationService.submitEvaluation(id, mentorId);
        return ResponseEntity.ok(Map.of("message", "Gửi đánh giá thành công"));
    }
}