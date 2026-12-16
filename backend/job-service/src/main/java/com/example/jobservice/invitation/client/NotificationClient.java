package com.example.jobservice.invitation.client;
import java.util.UUID;
public interface NotificationClient {
    void sendJobInvitation(UUID candidateId, UUID invitationId, UUID jobId, String companyName, String jobTitle);
    default void sendJobPendingNotification(UUID recipientId, UUID jobId, String companyName, String jobTitle) {}
}

