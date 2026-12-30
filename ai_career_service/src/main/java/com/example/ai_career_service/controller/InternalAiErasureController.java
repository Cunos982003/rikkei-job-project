package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.service.CandidateContextService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/ai/internal", "/internal"})
public class InternalAiErasureController {

    private final JdbcTemplate jdbcTemplate;
    private CandidateContextService candidateContextService;

    @Autowired(required = false)
    public void setCandidateContextService(CandidateContextService candidateContextService) {
        this.candidateContextService = candidateContextService;
    }

    public InternalAiErasureController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Operation(summary = "Xóa và ẩn danh dữ liệu AI Career theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserAiData(@PathVariable UUID userId) {
        jdbcTemplate.update(
                "DELETE FROM chat_messages WHERE conversation_id IN (SELECT id FROM chat_conversations WHERE user_id = ?)",
                userId);
        jdbcTemplate.update("DELETE FROM chat_conversations WHERE user_id = ?", userId);
        jdbcTemplate.update(
                "DELETE FROM practice_questions WHERE practice_id IN (SELECT id FROM interview_practices WHERE user_id = ?)",
                userId);
        jdbcTemplate.update("DELETE FROM interview_practices WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM ai_practice_usage WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM ai_drafts WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM ai_draft_usage WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM job_recommendations WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM ai_usage WHERE user_id = ?", userId);
        jdbcTemplate.update(
                "UPDATE ai_logs SET user_id = NULL, prompt_masked = '[ERASED]', response = '[ERASED]' WHERE user_id = ?",
                userId);
        if (candidateContextService != null) {
            candidateContextService.evictFullNameCache(userId);
        }
        return ResponseEntity.ok(ApiResponse.success("Đã xóa và ẩn danh dữ liệu AI Career của người dùng", null));
    }
}
