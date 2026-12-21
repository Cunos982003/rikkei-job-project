package com.example.recruitment_service.controller;

import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.InternshipPlacementService;
import com.example.recruitment_service.service.InternshipPlacementService.PlaceInternRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InternshipPlacementControllerTest {

    @Test
    void placeInternWithoutHiredApplicationReturns409Conflict() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(recruitmentRepo.findByJobIdAndUserIdAndStatus(jobId, userId, RecruitmentStatus.HIRED))
                .thenReturn(Optional.empty());

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "STAFF", null, "staff@rikkei.vn");

        assertThatThrownBy(() -> controller.createPlacement(new PlaceInternRequest(jobId, userId, "IOC-2026-B1"), staff))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(pmClient, never()).addBatchMember(any(), any());
        verify(placementRepo, never()).save(any());
    }

    @Test
    void placeInternSuccessCallsMockWithExpectedLmsUserIdAndBatchId() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");
        UUID appId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();

        Recruitment hired = new Recruitment();
        hired.setId(appId);
        hired.setJob_id(jobId);
        hired.setUser_id(userId);
        hired.setCandidate_email("candidate1@rikkeijobs.test");
        hired.setStatus(RecruitmentStatus.HIRED);

        when(recruitmentRepo.findByJobIdAndUserIdAndStatus(jobId, userId, RecruitmentStatus.HIRED))
                .thenReturn(Optional.of(hired));
        when(placementRepo.existsByJobIdAndUserIdAndStatus(jobId, userId, InternshipPlacement.Status.PLACED))
                .thenReturn(false);
        when(placementRepo.save(any(InternshipPlacement.class))).thenAnswer(inv -> {
            InternshipPlacement p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal staff = new UserPrincipal(staffId, "STAFF", null, "staff@rikkei.vn");

        var response = controller.createPlacement(new PlaceInternRequest(jobId, userId, "IOC-2026-B1"), staff);

        verify(pmClient).addBatchMember("IOC-2026-B1", "std-001");
        verify(placementRepo).save(any(InternshipPlacement.class));
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data().batchId()).isEqualTo("IOC-2026-B1");
        assertThat(response.getBody().data().lmsUserId()).isEqualTo("std-001");
        assertThat(response.getBody().data().status()).isEqualTo("PLACED");
    }

    @Test
    void placeInternWhenMockFailsDoesNotSavePlacement() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Recruitment hired = new Recruitment();
        hired.setId(UUID.randomUUID());
        hired.setJob_id(jobId);
        hired.setUser_id(userId);
        hired.setCandidate_email("candidate2@rikkeijobs.test");
        hired.setStatus(RecruitmentStatus.HIRED);

        when(recruitmentRepo.findByJobIdAndUserIdAndStatus(jobId, userId, RecruitmentStatus.HIRED))
                .thenReturn(Optional.of(hired));
        when(placementRepo.existsByJobIdAndUserIdAndStatus(jobId, userId, InternshipPlacement.Status.PLACED))
                .thenReturn(false);
        doThrow(new ApiException(HttpStatus.BAD_GATEWAY, "Mock down"))
                .when(pmClient).addBatchMember(eq("IOC-2026-B1"), eq("std-002"));

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "STAFF", null, "staff@rikkei.vn");

        assertThatThrownBy(() -> controller.createPlacement(new PlaceInternRequest(jobId, userId, "IOC-2026-B1"), staff))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        verify(placementRepo, never()).save(any());
    }

    @Test
    void hr1OnlySeesCompanyAInterns() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID companyA = UUID.randomUUID();
        UUID appA = UUID.randomUUID();
        UUID appB = UUID.randomUUID();
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        InternshipPlacement placementA = new InternshipPlacement();
        placementA.setId(UUID.randomUUID());
        placementA.setJobId(UUID.randomUUID());
        placementA.setUserId(userA);
        placementA.setApplicationId(appA);
        placementA.setBatchId("IOC-2026-B1");
        placementA.setStatus(InternshipPlacement.Status.PLACED);
        placementA.setPlacedAt(Instant.now());

        InternshipPlacement placementB = new InternshipPlacement();
        placementB.setId(UUID.randomUUID());
        placementB.setJobId(UUID.randomUUID());
        placementB.setUserId(userB);
        placementB.setApplicationId(appB);
        placementB.setBatchId("IOC-2026-B2");
        placementB.setStatus(InternshipPlacement.Status.PLACED);
        placementB.setPlacedAt(Instant.now());

        Recruitment recA = new Recruitment();
        recA.setId(appA);
        recA.setCompany_id(companyA);
        recA.setUser_id(userA);
        recA.setCandidate_email("internA@rikkei.vn");

        when(placementRepo.findByCompanyIdAndStatusOrderByPlacedAtDesc(companyA, InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placementA));
        when(recruitmentRepo.findByCompanyIdAndIdIn(eq(companyA), any()))
                .thenReturn(List.of(recA));
        when(userClient.getUserNamesByIds(anySet()))
                .thenReturn(Map.of(userA, "Nguyễn Văn A"));

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal hr1 = new UserPrincipal(UUID.randomUUID(), "HR", companyA, "hr1@companyA.vn");

        var response = controller.getCompanyInterns(hr1);
        assertThat(response.getBody()).isNotNull();
        var interns = response.getBody().data();
        assertThat(interns).hasSize(1);
        assertThat(interns.get(0).userId()).isEqualTo(userA);
        assertThat(interns.get(0).internName()).isEqualTo("Nguyễn Văn A");
        assertThat(interns.get(0).batchId()).isEqualTo("IOC-2026-B1");
    }

    @Test
    void hr2ViewingCompanyAInternDetailReturns404() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID companyB = UUID.randomUUID();
        UUID userA = UUID.randomUUID();
        UUID appA = UUID.randomUUID();

        InternshipPlacement placementA = new InternshipPlacement();
        placementA.setId(UUID.randomUUID());
        placementA.setJobId(UUID.randomUUID());
        placementA.setUserId(userA);
        placementA.setApplicationId(appA);
        placementA.setBatchId("IOC-2026-B1");
        placementA.setStatus(InternshipPlacement.Status.PLACED);

        when(placementRepo.findByUserIdAndStatusOrderByPlacedAtDesc(userA, InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placementA));
        when(recruitmentRepo.findByCompanyIdAndIdIn(eq(companyB), any()))
                .thenReturn(List.of());

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal hr2 = new UserPrincipal(UUID.randomUUID(), "HR", companyB, "hr2@companyB.vn");

        assertThatThrownBy(() -> controller.getCompanyInternDetail(userA, hr2))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void hr1ViewingCompanyAInternDetailDefaultsToDangThucTapWhenNoFinalScore() {
        InternshipPlacementRepository placementRepo = mock(InternshipPlacementRepository.class);
        RecruitmentRepository recruitmentRepo = mock(RecruitmentRepository.class);
        PmBatchClient pmClient = mock(PmBatchClient.class);
        UserClient userClient = mock(UserClient.class);

        UUID companyA = UUID.randomUUID();
        UUID userA = UUID.randomUUID();
        UUID appA = UUID.randomUUID();

        InternshipPlacement placementA = new InternshipPlacement();
        placementA.setId(UUID.randomUUID());
        placementA.setJobId(UUID.randomUUID());
        placementA.setUserId(userA);
        placementA.setApplicationId(appA);
        placementA.setBatchId("IOC-2026-B1");
        placementA.setStatus(InternshipPlacement.Status.PLACED);
        placementA.setPlacedAt(Instant.now());

        Recruitment recA = new Recruitment();
        recA.setId(appA);
        recA.setCompany_id(companyA);
        recA.setUser_id(userA);
        recA.setCandidate_email("internA@rikkei.vn");

        when(placementRepo.findByUserIdAndStatusOrderByPlacedAtDesc(userA, InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placementA));
        when(recruitmentRepo.findByCompanyIdAndIdIn(eq(companyA), any()))
                .thenReturn(List.of(recA));
        when(userClient.getUserNamesByIds(anySet()))
                .thenReturn(Map.of(userA, "Nguyễn Văn A"));

        InternshipPlacementService service = new InternshipPlacementService(
                placementRepo, recruitmentRepo, pmClient, userClient,
                "http://localhost:8085", "http://localhost:8082", "token");
        InternshipPlacementController controller = new InternshipPlacementController(service);
        UserPrincipal hr1 = new UserPrincipal(UUID.randomUUID(), "HR", companyA, "hr1@companyA.vn");

        var response = controller.getCompanyInternDetail(userA, hr1);
        assertThat(response.getBody()).isNotNull();
        var detail = response.getBody().data();
        assertThat(detail.internName()).isEqualTo("Nguyễn Văn A");
        assertThat(detail.finalScore()).isNull();
        assertThat(detail.status()).isEqualTo("Đang thực tập");
    }
}
