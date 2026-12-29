package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.CreateEvaluationLinkRequest;
import com.example.recruitment_service.dto.EvaluationFormResponse;
import com.example.recruitment_service.dto.EvaluationLinkResponse;
import com.example.recruitment_service.entity.EvaluationLink;
import com.example.recruitment_service.exception.InvalidEvaluationLinkException;
import com.example.recruitment_service.exception.UnauthorizedException;
import com.example.recruitment_service.repository.EvaluationLinkRepository;
import com.example.recruitment_service.service.EvaluationLinkService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvaluationLinkControllerTest {

    @Mock
    private EvaluationLinkRepository linkRepository;

    @Test
    void createEvaluationLink_rejectsMissingOrWrongServiceKey() {
        EvaluationLinkService service = new EvaluationLinkService(linkRepository);
        EvaluationLinkController controller = new EvaluationLinkController(service);
        ReflectionTestUtils.setField(controller, "expectedServiceKey", "pm-service-key");

        CreateEvaluationLinkRequest req = new CreateEvaluationLinkRequest("mentor@rikkei.edu.vn", "std-001", "IOC-2026-Q2");

        assertThatThrownBy(() -> controller.createEvaluationLink(null, req))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> controller.createEvaluationLink("wrong-key", req))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void createEvaluationLink_storesOnlyHashedTokenAndAcceptsStringIds() {
        EvaluationLinkService service = new EvaluationLinkService(linkRepository);
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "http://localhost:5173");
        EvaluationLinkController controller = new EvaluationLinkController(service);
        ReflectionTestUtils.setField(controller, "expectedServiceKey", "pm-service-key");

        when(linkRepository.save(any(EvaluationLink.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateEvaluationLinkRequest req = new CreateEvaluationLinkRequest("mentor@rikkei.edu.vn", "std-001", "IOC-2026-Q2");
        var response = controller.createEvaluationLink("pm-service-key", req);
        EvaluationLinkResponse res = response.getBody().data();

        assertThat(res.url()).startsWith("http://localhost:5173/evaluate/");
        String rawToken = res.url().substring("http://localhost:5173/evaluate/".length());
        assertThat(rawToken.length()).isGreaterThanOrEqualTo(43);

        ArgumentCaptor<EvaluationLink> captor = ArgumentCaptor.forClass(EvaluationLink.class);
        verify(linkRepository).save(captor.capture());
        EvaluationLink saved = captor.getValue();
        assertThat(saved.getTokenHash()).hasSize(64);
        assertThat(saved.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(saved.getLmsUserId()).isEqualTo("std-001");
        assertThat(saved.getBatchId()).isEqualTo("IOC-2026-Q2");
        assertThat(saved.getExpiresAt()).isAfter(Instant.now().plus(6, ChronoUnit.DAYS));
    }

    @Test
    void resolveToken_rejectsExpiredAndTamperedTokens() {
        EvaluationLinkService service = new EvaluationLinkService(linkRepository);

        when(linkRepository.findByTokenHash(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resolveToken("tampered-token"))
                .isInstanceOf(InvalidEvaluationLinkException.class);

        EvaluationLink expired = new EvaluationLink();
        expired.setTokenHash("abc");
        expired.setExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        when(linkRepository.findByTokenHash(any())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.resolveToken("expired-token"))
                .isInstanceOf(InvalidEvaluationLinkException.class)
                .hasMessageContaining("hết hạn");
    }

    @Test
    void evaluationFormResponse_fiveArgConstructorDefaultsReadOnlyFlag() {
        UUID evalId = UUID.randomUUID();
        EvaluationFormResponse res = new EvaluationFormResponse(evalId, "SUBMITTED", true, "Nguyen Van A", "IOC-2026-Q2");
        assertThat(res.evaluationId()).isEqualTo(evalId);
        assertThat(res.readOnly()).isTrue();
    }

    @Test
    void exchangeEvaluationLink_acceptsPostBodyAndDelegatesToService() {
        EvaluationLinkService mockService = mock(EvaluationLinkService.class);
        EvaluationLinkController controller = new EvaluationLinkController(mockService);
        UUID evalId = UUID.randomUUID();
        EvaluationFormResponse expected = new EvaluationFormResponse(evalId, "DRAFT", false, "Le Van B", "IOC-2026-Q2");
        when(mockService.resolveAndBuildForm("raw-token-abc")).thenReturn(expected);

        var response = controller.exchangeEvaluationLink(
                new EvaluationLinkController.ExchangeEvaluationLinkRequest("raw-token-abc"));

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data()).isEqualTo(expected);
        verify(mockService).resolveAndBuildForm("raw-token-abc");
    }
}
