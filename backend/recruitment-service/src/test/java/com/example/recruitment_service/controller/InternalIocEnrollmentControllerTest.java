package com.example.recruitment_service.controller;

import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService;
import com.example.recruitment_service.service.InternshipBatchService;
import com.example.recruitment_service.service.InternshipPlacementService;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocEnrollRequest;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocEnrollResponse;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocUnenrollRequest;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocUnenrollResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InternalIocEnrollmentControllerTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsJwtOnlyUsersAndBlankConfiguredTokenWhileAllowingValidInternalToken() {
        InternshipPlacementService placementService = mock(InternshipPlacementService.class);
        InternshipBatchService batchService = mock(InternshipBatchService.class);
        CandidateInternshipEligibilityService eligibilityService = mock(CandidateInternshipEligibilityService.class);

        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        InternalIocEnrollRequest enrollReq = new InternalIocEnrollRequest(jobId, UUID.randomUUID(), "IOC-1", null, null, null, List.of());
        InternalIocUnenrollRequest unenrollReq = new InternalIocUnenrollRequest(jobId, userId, null, "test");

        // Even if SecurityContext holds a CANDIDATE/ADMIN JWT, internal controller must reject without valid internal token
        UserPrincipal candidate = new UserPrincipal(userId, "CANDIDATE", null, "cand@test.local");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(candidate, "jwt", List.of(new SimpleGrantedAuthority("ROLE_CANDIDATE"))));

        InternalIocEnrollmentController blankTokenController = new InternalIocEnrollmentController(placementService, "");
        assertThat(blankTokenController.bulkEnrollIoc(enrollReq, "").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(blankTokenController.unenrollIoc(unenrollReq, "local-internal-token").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        InternalIocEnrollmentController controller = new InternalIocEnrollmentController(placementService, "valid-internal-secret");
        controller.setBatchService(batchService);
        controller.setEligibilityService(eligibilityService);

        assertThat(controller.bulkEnrollIoc(enrollReq, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.unenrollIoc(unenrollReq, "wrong").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getCandidatePlacements(userId, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getCandidatePlacementStatuses(userId, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getIocBatches(false, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getCandidateActiveInternship(userId, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.checkCandidatesActiveInternships(null, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(placementService, batchService, eligibilityService);

        when(placementService.bulkEnrollInternalIoc(enrollReq)).thenReturn(new InternalIocEnrollResponse(0, List.of(), List.of()));
        when(placementService.unenrollInternalIoc(unenrollReq)).thenReturn(new InternalIocUnenrollResponse(false, false));
        when(placementService.getCandidatePlacementStatuses(userId)).thenReturn(List.of());

        assertThat(controller.bulkEnrollIoc(enrollReq, "valid-internal-secret").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(controller.unenrollIoc(unenrollReq, "valid-internal-secret").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(controller.getCandidatePlacementStatuses(userId, "valid-internal-secret").getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(placementService).bulkEnrollInternalIoc(enrollReq);
        verify(placementService).unenrollInternalIoc(unenrollReq);
        verify(placementService).getCandidatePlacementStatuses(userId);
    }
}
