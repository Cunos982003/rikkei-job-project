package com.example.recruitment_service.controller;

import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.repository.RecruitmentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InternalRecruitmentControllerTest {

    @Test
    void requiresConfiguredInternalServiceTokenAndRejectsInvalidOrMissing() {
        RecruitmentRepository repo = mock(RecruitmentRepository.class);
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        InternalRecruitmentController unconfiguredController = new InternalRecruitmentController(repo, "");
        ResponseStatusException unconfiguredEx = assertThrows(
                ResponseStatusException.class,
                () -> unconfiguredController.hasActiveApplication(companyId, userId, ""));
        assertEquals(HttpStatus.FORBIDDEN, unconfiguredEx.getStatusCode());

        InternalRecruitmentController controller = new InternalRecruitmentController(repo, "internal-secret");
        ResponseStatusException missingEx = assertThrows(
                ResponseStatusException.class,
                () -> controller.hasActiveApplication(companyId, userId, null));
        assertEquals(HttpStatus.FORBIDDEN, missingEx.getStatusCode());

        ResponseStatusException wrongEx = assertThrows(
                ResponseStatusException.class,
                () -> controller.hasActiveApplication(companyId, userId, "wrong"));
        assertEquals(HttpStatus.FORBIDDEN, wrongEx.getStatusCode());
        verifyNoInteractions(repo);

        when(repo.findActiveApplicantUserIdsByCompany(
                companyId,
                java.util.List.of(userId),
                java.util.List.of(RecruitmentStatus.WITHDRAWN, RecruitmentStatus.REJECTED)))
                .thenReturn(java.util.List.of(userId));
        var ok = controller.hasActiveApplication(companyId, userId, "internal-secret");
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals(Boolean.TRUE, ok.getBody());
        verify(repo).findActiveApplicantUserIdsByCompany(
                companyId,
                java.util.List.of(userId),
                java.util.List.of(RecruitmentStatus.WITHDRAWN, RecruitmentStatus.REJECTED));
    }
}
