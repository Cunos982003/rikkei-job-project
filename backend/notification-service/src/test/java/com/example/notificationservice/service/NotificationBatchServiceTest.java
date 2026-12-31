package com.example.notificationservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.notificationservice.dto.CreateNotificationRequest;
import com.example.notificationservice.dto.NotificationDto;
import com.example.notificationservice.entity.Notification;
import com.example.notificationservice.enums.NotificationType;
import com.example.notificationservice.repository.NotificationRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationBatchServiceTest {

    @Test
    void createNotificationsBatchCreatesAllValidItemsAndSkipsFailures() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationSseService sseService = mock(NotificationSseService.class);
        NotificationService service = new NotificationService(repository, sseService, null);

        when(repository.findByUserIdAndIdempotencyKey(any(), any())).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            if ("bad-user".equals(n.getUserId())) {
                throw new RuntimeException("simulated db error");
            }
            n.setId(UUID.randomUUID());
            return n;
        });

        CreateNotificationRequest r1 = new CreateNotificationRequest(
                "user-1", "HR", NotificationType.INTERVIEW_SCHEDULED, "Title 1", "Body 1", "/hr/interviews", null, "k1");
        CreateNotificationRequest rBad = new CreateNotificationRequest(
                "bad-user", "HR", NotificationType.INTERVIEW_SCHEDULED, "Title Bad", "Body Bad", "/hr/interviews", null, "k2");
        CreateNotificationRequest r2 = new CreateNotificationRequest(
                "user-2", "HR", NotificationType.INTERVIEW_SCHEDULED, "Title 2", "Body 2", "/hr/interviews", null, "k3");

        List<NotificationDto> created = service.createNotificationsBatch(List.of(r1, rBad, r2));

        assertThat(created).hasSize(2);
        assertThat(created).extracting(NotificationDto::userId).containsExactly("user-1", "user-2");
    }
}
