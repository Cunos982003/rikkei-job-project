package com.example.recruitment_service.controller;

import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternalMentorRoundControllerTest {

    @Test
    void returnsRoundsAssignedToMentorEmailAndRejectsInvalidToken() {
        InterviewRoundRepository repo = mock(InterviewRoundRepository.class);
        InternalMentorRoundController controller = new InternalMentorRoundController(repo, "secret-token");

        ResponseStatusException forbidden = assertThrows(
                ResponseStatusException.class,
                () -> controller.getMentorInterviewRounds("mentor1@rikkei.vn", "wrong-token"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        UUID recId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID roundId = UUID.randomUUID();

        Recruitment recruitment = new Recruitment();
        recruitment.setId(recId);
        recruitment.setJobId(jobId);
        recruitment.setUserId(userId);
        recruitment.setCandidateEmail("cand@rikkei.vn");

        InterviewRound round = new InterviewRound();
        round.setId(roundId);
        round.setRoundNo(1);
        round.setName("Kỹ thuật");
        round.setInterviewerEmail("mentor1@rikkei.vn");
        round.setScheduledAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        round.setRecruitment(recruitment);

        when(repo.findByInterviewerEmail("mentor1@rikkei.vn")).thenReturn(List.of(round));

        var response = controller.getMentorInterviewRounds("mentor1@rikkei.vn", "secret-token");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().size());
        assertEquals(roundId, response.getBody().get(0).interviewRoundId());
        assertEquals(userId, response.getBody().get(0).candidateUserId());
        verify(repo).findByInterviewerEmail("mentor1@rikkei.vn");

        InternalMentorRoundController blankTokenController = new InternalMentorRoundController(repo, "");
        ResponseStatusException unconfigured = assertThrows(
                ResponseStatusException.class,
                () -> blankTokenController.getMentorInterviewRounds("mentor1@rikkei.vn", ""));
        assertEquals(HttpStatus.FORBIDDEN, unconfigured.getStatusCode());
    }
}
