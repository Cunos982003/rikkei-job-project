package com.example.recruitment_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.NotificationClient;

@ExtendWith(MockitoExtension.class)
class RecruitmentEmailNotifierTest {
    private static final UUID RECRUITMENT_ID = UUID.randomUUID();

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock
    private JavaMailSender mailSender;
    @Mock
    private NotificationClient notificationClient;
    @Mock
    private AuthHrClient authHrClient;

    @Test
    void sendsStatusChangeEmailToCandidate() {
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(
                mailSenderProvider, "recruitment@example.test", "smtp.example.test");

        notifier.notifyCandidate(new RecruitmentStatusChangedEvent(
                RECRUITMENT_ID,
                "candidate@example.test",
                RecruitmentStatus.SUBMITTED,
                RecruitmentStatus.SCREENING));

        verify(mailSender).send(argThat((SimpleMailMessage message) ->
                message.getTo().length == 1
                        && "candidate@example.test".equals(message.getTo()[0])
                        && message.getText().contains("SUBMITTED")
                        && message.getText().contains("SCREENING")));
    }

    @Test
    void handlesCandidateMailFailureWithoutPropagatingIt() {
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        org.springframework.mail.MailSendException failure =
                new org.springframework.mail.MailSendException("SMTP unavailable");
        doThrow(failure).when(mailSender).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(
                mailSenderProvider, "recruitment@example.test", "smtp.example.test");

        notifier.notifyCandidate(new RecruitmentStatusChangedEvent(
                RECRUITMENT_ID,
                "candidate@example.test",
                RecruitmentStatus.SUBMITTED,
                RecruitmentStatus.SCREENING));

        verify(mailSender).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
    }

    @Test
    void deliversStatusChangeEventsAfterCommit() throws Exception {
        TransactionalEventListener listener = RecruitmentEmailNotifier.class
                .getMethod("notifyCandidate", RecruitmentStatusChangedEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertNotNull(listener);
        assertEquals(TransactionPhase.AFTER_COMMIT, listener.phase());
    }

    @Test
    void sendsInAppSubmittedConfirmationToCandidateAndHr() {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID candidateUserId = UUID.randomUUID();
        UUID hrUserId = UUID.randomUUID();
        when(authHrClient.findActiveHrAccountsByCompany(companyId))
                .thenReturn(List.of(new AuthHrClient.HrAccount(hrUserId, "hr@example.test")));

        RecruitmentEmailNotifier notifier = new RecruitmentEmailNotifier(
                mailSenderProvider,
                "recruitment@example.test",
                "",
                notificationClient,
                authHrClient);

        notifier.notifyHr(new RecruitmentSubmittedEvent(
                RECRUITMENT_ID,
                jobId,
                companyId,
                candidateUserId,
                "candidate@example.test",
                "Rikkei",
                List.of("hr@example.test")));

        verify(notificationClient).sendNotification(
                hrUserId,
                "HR",
                "APPLICATION_SUBMITTED",
                "Có hồ sơ ứng tuyển mới",
                "candidate@example.test vừa nộp hồ sơ ứng tuyển mới.",
                "/hr/applications/" + RECRUITMENT_ID,
                Map.of(
                        "kind", "NEW_APPLICATION",
                        "recruitmentId", RECRUITMENT_ID.toString(),
                        "jobId", jobId.toString()));

        verify(notificationClient).sendNotification(
                candidateUserId,
                "CANDIDATE",
                "APPLICATION_SUBMITTED",
                "Đã nộp hồ sơ ứng tuyển thành công",
                "Hồ sơ ứng tuyển của bạn tới Rikkei đã được ghi nhận và gửi tới nhà tuyển dụng.",
                "/candidate/recruitments",
                Map.of(
                        "kind", "APPLICATION_SUBMITTED",
                        "recruitmentId", RECRUITMENT_ID.toString(),
                        "jobId", jobId.toString()));
    }
}
