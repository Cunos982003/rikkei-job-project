package com.example.recruitment_service.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.EntityManager;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InterviewRoundRepositoryTest {

    @Autowired
    private InterviewRoundRepository rounds;

    @Autowired
    private InterviewSlotRepository slots;

    @Autowired
    private RecruitmentRepository recruitments;

    @Autowired
    private EntityManager entityManager;

    @Test
    void persistsRoundsWithSequentialNumbersAndNullSchedule() {
        Recruitment recruitment = createRecruitment();
        rounds.saveAndFlush(round(recruitment, 1, 0));
        rounds.saveAndFlush(round(recruitment, 2, 100));
        rounds.saveAndFlush(round(recruitment, 3, null));
        entityManager.clear();

        List<InterviewRound> persisted = rounds.findByRecruitment_IdOrderByRoundNoAsc(recruitment.getId());

        assertThat(persisted).extracting(InterviewRound::getRoundNo).containsExactly(1, 2, 3);
        assertThat(persisted).extracting(InterviewRound::getScheduledAt).containsOnlyNulls();
        assertThat(persisted).extracting(InterviewRound::getResult)
                .containsOnly(InterviewRoundResult.PENDING);
        assertThat(persisted).extracting(InterviewRound::getScore).containsExactly(0, 100, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    void rejectsScoresOutsideZeroToHundred(int score) {
        Recruitment recruitment = createRecruitment();

        assertThatThrownBy(() -> rounds.saveAndFlush(round(recruitment, 1, score)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findCompanyRoundsWithSlotsReturnsOnlyCompanyRoundsHavingProposedSlots() {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();

        Recruitment recA = createRecruitmentForCompany(companyA);
        Recruitment recB = createRecruitmentForCompany(companyB);

        InterviewRound roundWithSlots = rounds.saveAndFlush(round(recA, 1, null));
        rounds.saveAndFlush(round(recA, 2, null)); // no slots yet
        InterviewRound otherCompanyRoundWithSlots = rounds.saveAndFlush(round(recB, 1, null));

        slots.saveAndFlush(slot(roundWithSlots));
        slots.saveAndFlush(slot(otherCompanyRoundWithSlots));
        entityManager.clear();

        List<InterviewRound> found = rounds.findCompanyRoundsWithSlots(companyA);

        assertThat(found).hasSize(1);
        assertThat(found.get(0).getId()).isEqualTo(roundWithSlots.getId());
    }

    @Test
    void claimPendingInvitationExpirationTransitionsFlagAtomicallyAndAllowsExpiredSlotStatus() {
        Recruitment rec = createRecruitmentForCompany(UUID.randomUUID());
        InterviewRound pendingRound = round(rec, 1, null);
        pendingRound.setPendingInvitation(true);
        pendingRound = rounds.saveAndFlush(pendingRound);

        InterviewSlot expiredSlot = slot(pendingRound);
        expiredSlot.setStatus(InterviewSlotStatus.EXPIRED);
        slots.saveAndFlush(expiredSlot);
        entityManager.clear();

        assertThat(rounds.findPendingInvitationRounds()).extracting(InterviewRound::getId).contains(pendingRound.getId());

        int firstClaim = rounds.claimPendingInvitationExpiration(pendingRound.getId());
        int secondClaim = rounds.claimPendingInvitationExpiration(pendingRound.getId());

        assertThat(firstClaim).isEqualTo(1);
        assertThat(secondClaim).isEqualTo(0);
    }

    private Recruitment createRecruitment() {
        return createRecruitmentForCompany(null);
    }

    private Recruitment createRecruitmentForCompany(UUID companyId) {
        Recruitment recruitment = new Recruitment();
        recruitment.setUser_id(UUID.randomUUID());
        recruitment.setJob_id(UUID.randomUUID());
        recruitment.setCompany_id(companyId);
        recruitment.setStatus(RecruitmentStatus.INTERVIEW);
        return recruitments.saveAndFlush(recruitment);
    }

    private InterviewSlot slot(InterviewRound round) {
        InterviewSlot slot = new InterviewSlot();
        slot.setRound(round);
        Instant start = Instant.now().plus(24, ChronoUnit.HOURS);
        slot.setStartAt(start);
        slot.setEndAt(start.plus(1, ChronoUnit.HOURS));
        slot.setStatus(InterviewSlotStatus.OPEN);
        return slot;
    }

    private InterviewRound round(Recruitment recruitment, int roundNo, Integer score) {
        InterviewRound round = new InterviewRound();
        round.setRecruitment(recruitment);
        round.setRoundNo(roundNo);
        round.setName("Round " + roundNo);
        round.setScore(score);
        return round;
    }
}
