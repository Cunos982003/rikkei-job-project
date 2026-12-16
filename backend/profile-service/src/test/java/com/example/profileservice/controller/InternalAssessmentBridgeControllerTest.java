package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalAssessmentBridgeControllerTest {

    @Mock
    private CandidateProfileRepository profileRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    private InternalAssessmentBridgeController controller;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        controller = new InternalAssessmentBridgeController(profileRepository, jdbcTemplate, "test-secret");
    }

    @Test
    void searchCandidates_rejectsInvalidToken() {
        ResponseEntity<ApiResponse<List<InternalAssessmentBridgeController.CandidateSummary>>> res =
                controller.searchCandidates("an", "wrong-token");
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchCandidates_returnsMatchesWithValidToken() {
        UUID uid = UUID.randomUUID();
        var item = new InternalAssessmentBridgeController.CandidateSummary(
                uid, "Nguyen Van An", "an@example.com", "JAVA-01", "PUBLIC");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(), any(), any(), any(), anyInt()))
                .thenReturn(List.of(item));

        ResponseEntity<ApiResponse<List<InternalAssessmentBridgeController.CandidateSummary>>> res =
                controller.searchCandidates("an", "test-secret");

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().data()).containsExactly(item);
    }

    @Test
    void checkVisibility_returnsTrueForPublicProfile() {
        UUID uid = UUID.randomUUID();
        CandidateProfile profile = new CandidateProfile();
        profile.setUserId(uid);
        profile.setVisibility(Visibility.PUBLIC);
        when(profileRepository.findByUserId(uid)).thenReturn(Optional.of(profile));

        ResponseEntity<ApiResponse<Boolean>> res = controller.checkVisibility(uid, "test-secret");
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().data()).isTrue();
    }

    @Test
    void getInternshipSummary_normalizesScoresOverTen() {
        UUID uid = UUID.randomUUID();
        when(jdbcTemplate.queryForList(anyString(), eq(BigDecimal.class), eq(uid)))
                .thenReturn(List.of(new BigDecimal("85.00"), new BigDecimal("8.50")));
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(uid)))
                .thenReturn(3);

        ResponseEntity<ApiResponse<InternalAssessmentBridgeController.InternshipSummary>> res =
                controller.getInternshipSummary(uid, "test-secret");

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().data().normalizedFinalScores()).containsExactly(8.5, 8.5);
        assertThat(res.getBody().data().hasAnyInternshipTask()).isTrue();
    }
}
