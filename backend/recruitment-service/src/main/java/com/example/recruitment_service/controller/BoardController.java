package com.example.recruitment_service.controller;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.dto.BoardDto;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.BoardService;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1")
public class BoardController {

    private final BoardService boardService;

    public BoardController(BoardService boardService) {
        this.boardService = boardService;
    }

    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Lấy bảng Kanban tuyển dụng")
    @GetMapping("/jobs/{id}/board")
    public ResponseEntity<ApiResponse<BoardDto.BoardResponseDto>> getBoard(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        BoardDto.BoardResponseDto board = boardService.getBoard(id, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Lấy bảng kanban thành công", board));
    }
}