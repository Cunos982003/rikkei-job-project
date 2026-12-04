package com.example.assessmentservice.evaluation.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/mentor")
public class MentorController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @GetMapping("/students")
    public ResponseEntity<?> getMyStudents(@RequestHeader("X-User-Id") UUID mentorId) {
        // Truy vấn lấy danh sách Candidate được phân công cho Mentor này
        String sql = """
            SELECT DISTINCT u.id as "userId", u.full_name as "fullName", u.email
            FROM evaluation_assignments ea
            JOIN users u ON ea.candidate_id = u.id
            WHERE ea.mentor_id = ? AND ea.status != 'CANCELLED'
        """;

        List<Map<String, Object>> students = jdbcTemplate.queryForList(sql, mentorId);
        return ResponseEntity.ok(Map.of("data", students));
    }
}