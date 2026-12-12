package com.example.authservice.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.authservice.dto.ApiResponse;
import com.example.authservice.entity.User;
import com.example.authservice.repository.UserRepository;

@RestController
@RequestMapping("/api/v1/auth/internal/users")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'INTERNAL_SERVICE')")
public class InternalUserLookupController {

    private final UserRepository userRepository;

    public InternalUserLookupController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/{userId}")
    public ResponseEntity<ApiResponse<InternalUserSummary>> getUserById(@PathVariable UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return ResponseEntity.ok(ApiResponse.ok("OK", new InternalUserSummary(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null)));
    }

    public record InternalUserSummary(UUID id, String email, String fullName, String role) {
    }
}
