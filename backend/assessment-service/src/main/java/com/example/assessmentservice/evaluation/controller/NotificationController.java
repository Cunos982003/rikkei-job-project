package com.example.assessmentservice.evaluation.controller;

import com.example.assessmentservice.evaluation.entity.Notification;
import com.example.assessmentservice.evaluation.repository.NotificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    @Autowired
    private NotificationRepository notificationRepo;

    @GetMapping("/unread")
    public ResponseEntity<?> getUnread(@RequestHeader("X-User-Id") UUID userId) {
        List<Notification> unread = notificationRepo.findByUserIdAndIsReadFalseOrderByCreatedAtDesc(userId);
        return ResponseEntity.ok(Map.of("count", unread.size(), "data", unread));
    }
}