package com.example.ai_career_service.exception;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.metrics.AiMetrics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ChatExceptionHandler {

    private AiMetrics aiMetrics;

    @Autowired(required = false)
    public void setAiMetrics(AiMetrics aiMetrics) {
        this.aiMetrics = aiMetrics;
    }

    @ExceptionHandler(QuotaExceededException.class)
    public ResponseEntity<ApiResponse<AiQuotaResponse>> handleQuotaExceeded(QuotaExceededException ex) {
        if (aiMetrics != null) {
            aiMetrics.recordQuotaExceeded();
        }
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(ApiResponse.error(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), ex.getQuota()));
    }

    @ExceptionHandler(AiDisabledException.class)
    public ResponseEntity<ApiResponse<Void>> handleAiDisabled(AiDisabledException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage()));
    }

    @ExceptionHandler(PromptInjectionException.class)
    public ResponseEntity<ApiResponse<Void>> handlePromptInjection(PromptInjectionException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(HttpStatus.BAD_REQUEST, ex.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus resolved = HttpStatus.resolve(ex.getStatusCode().value());
        HttpStatus status = resolved != null ? resolved : HttpStatus.INTERNAL_SERVER_ERROR;
        String message = (ex.getReason() != null && !ex.getReason().isBlank())
                ? ex.getReason()
                : status.getReasonPhrase();
        return ResponseEntity.status(status)
                .body(ApiResponse.error(status, message));
    }
}
