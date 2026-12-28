package com.example.notificationservice.controller;

import com.example.notificationservice.service.NotificationSseService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InternalNotificationErasureControllerTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private NotificationSseService notificationSseService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        InternalNotificationErasureController controller =
                new InternalNotificationErasureController(jdbcTemplate, notificationSseService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("DELETE /api/v1/notifications/internal/{userId}/erasure passes String userId to JdbcTemplate for VARCHAR(100) column")
    void eraseUserNotifications_passesStringUserIdToJdbcTemplate() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/notifications/internal/{userId}/erasure", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", is("Đã xóa dữ liệu thông báo của người dùng")));

        ArgumentCaptor<Object> paramCaptor = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate).update(
                eq("DELETE FROM notifications WHERE user_id = ?"),
                paramCaptor.capture());

        assertThat(paramCaptor.getValue())
                .isInstanceOf(String.class)
                .isEqualTo(userId.toString());
        verify(notificationSseService).closeUserConnections(userId.toString());
    }
}
