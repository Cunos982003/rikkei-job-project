package com.example.learningservice.controller;

import com.example.learningservice.client.JobServiceClient;
import com.example.learningservice.client.ProfileServiceClient;
import com.example.learningservice.exception.ForbiddenException;
import com.example.learningservice.model.dto.response.ApiResponse;
import com.example.learningservice.model.dto.response.LearningPathResponse;
import com.example.learningservice.security.UserContextHelper;
import com.example.learningservice.service.LearningPathService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping({"/api/v1/learning/mentor", "/learning/mentor"})
@RequiredArgsConstructor
@Tag(name = "Mentor Learning Path View", description = "Mentor xem lộ trình học bổ sung của thực tập sinh mình phụ trách")
public class MentorLearningPathController {

    private final LearningPathService learningPathService;
    private final UserContextHelper userContextHelper;
    private final JobServiceClient jobServiceClient;
    private ProfileServiceClient profileServiceClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProfileServiceClient(ProfileServiceClient profileServiceClient) {
        this.profileServiceClient = profileServiceClient;
    }

    @GetMapping("/candidates/{candidateId}/learning-path")
    @Operation(summary = "Xem lộ trình học tập bổ sung của thực tập sinh được phân công")
    public ResponseEntity<ApiResponse<LearningPathResponse>> getCandidateLearningPath(
            @PathVariable UUID candidateId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {

        UserContextHelper.ActorContext actor = userContextHelper.resolveMentorOrStaffContext(
                headerUserId, headerUserRole, authHeader);

        if ("MENTOR".equalsIgnoreCase(actor.role())) {
            boolean assignedInJob = jobServiceClient.isMentorAssignedToCandidate(
                    actor.userId(), actor.email(), candidateId);
            boolean assignedInProfile = !assignedInJob
                    && profileServiceClient != null
                    && profileServiceClient.isMentorAssignedToCandidate(
                            actor.userId(), actor.email(), candidateId);
            if (!assignedInJob && !assignedInProfile) {
                throw new ForbiddenException("Bạn chỉ được xem lộ trình học tập của thực tập sinh thuộc phạm vi phụ trách.");
            }
        }

        log.info("Actor userId={} (role={}) xem lộ trình học tập của candidateId={}",
                actor.userId(), actor.role(), candidateId);

        LearningPathResponse response = learningPathService.getMyLearningPath(candidateId, authHeader);
        if (response != null) {
            return ResponseEntity.ok(ApiResponse.success("Lấy lộ trình học tập của thực tập sinh thành công", response));
        }
        return ResponseEntity.ok(ApiResponse.success("Thực tập sinh chưa có lộ trình học tập nào được tạo", null));
    }
}
