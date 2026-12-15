package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.service.InternshipSyncService;
import com.example.profileservice.service.ProfileVisibilityService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternshipControllerTest {

    @Test
    void syncAndGet_requiresAuthenticationAndReturnsSyncedList() {
        InternshipSyncService syncService = mock(InternshipSyncService.class);
        ProfileVisibilityService visibilityService = mock(ProfileVisibilityService.class);
        InternshipController controller = new InternshipController(syncService, visibilityService);

        ResponseEntity<ApiResponse<List<Map<String, Object>>>> unauth = controller.syncAndGet(null);
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());

        UUID userId = UUID.randomUUID();
        when(syncService.getInternshipsWithTasks(userId))
                .thenReturn(List.of(Map.of("batch_id", "IOC-2026-B1")));

        ResponseEntity<ApiResponse<List<Map<String, Object>>>> ok = controller.syncAndGet(userId);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertNotNull(ok.getBody());
        assertEquals(1, ok.getBody().data().size());
        verify(syncService).syncUserInternships(userId);
    }

    @Test
    void getUserInternships_enforcesVisibilityAndSyncsForSelf() {
        InternshipSyncService syncService = mock(InternshipSyncService.class);
        ProfileVisibilityService visibilityService = mock(ProfileVisibilityService.class);
        InternshipController controller = new InternshipController(syncService, visibilityService);

        UUID candidateId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();

        when(visibilityService.canViewProfile(hrId, candidateId)).thenReturn(false);
        ResponseEntity<ApiResponse<List<Map<String, Object>>>> hidden =
                controller.getUserInternships(candidateId, hrId);
        assertEquals(HttpStatus.NOT_FOUND, hidden.getStatusCode());

        when(visibilityService.canViewProfile(candidateId, candidateId)).thenReturn(true);
        when(syncService.getInternshipsWithTasks(candidateId)).thenReturn(List.of());
        ResponseEntity<ApiResponse<List<Map<String, Object>>>> selfOk =
                controller.getUserInternships(candidateId, candidateId);
        assertEquals(HttpStatus.OK, selfOk.getStatusCode());
        verify(syncService).syncUserInternships(candidateId);
    }
}
