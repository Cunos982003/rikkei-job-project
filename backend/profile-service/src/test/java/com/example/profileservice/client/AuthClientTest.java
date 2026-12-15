package com.example.profileservice.client;

import com.example.profileservice.dto.AuthUserDto;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuthClientTest {

    private MockWebServer mockWebServer;
    private AuthClient authClient;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
        authClient = new AuthClient(mockWebServer.url("/").toString());
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    void getUserByIdUnwrapsApiResponseEnvelope() {
        UUID userId = UUID.randomUUID();
        mockWebServer.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "success": true,
                          "statusCode": 200,
                          "message": "Lấy thông tin người dùng thành công",
                          "data": {
                            "id": "%s",
                            "lmsUserId": "lms-mentor-1",
                            "email": "mentor1@rikkeijobs.test",
                            "fullName": "Phạm Minh Đức",
                            "role": "ROLE_MENTOR",
                            "companyId": null,
                            "mustChangePassword": false,
                            "status": "ACTIVE"
                          }
                        }
                        """.formatted(userId)));

        AuthUserDto dto = authClient.getUserById(userId, "internal-secret").block();

        assertNotNull(dto);
        assertEquals(userId, dto.id());
        assertEquals("mentor1@rikkeijobs.test", dto.email());
        assertEquals("Phạm Minh Đức", dto.fullName());
        assertEquals("ROLE_MENTOR", dto.role());
    }

    @Test
    void getUserByIdIgnoresAuthServiceEnvelopeFieldsAndTrimsInternalToken() throws InterruptedException {
        UUID userId = UUID.randomUUID();
        mockWebServer.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "success": true,
                          "statusCode": 200,
                          "message": "Lấy thông tin người dùng thành công",
                          "data": {
                            "id": "%s",
                            "lmsUserId": "lms-mentor-1",
                            "email": "mentor1@rikkeijobs.test",
                            "fullName": "Phạm Minh Đức",
                            "role": "MENTOR",
                            "companyId": null,
                            "mustChangePassword": false,
                            "status": "ACTIVE",
                            "extraField": "ignored"
                          },
                          "timestamp": "2026-12-15T11:00:00.1234567",
                          "code": null,
                          "status": null,
                          "unknownEnvelopeProp": true
                        }
                        """.formatted(userId)));

        AuthUserDto dto = authClient.getUserById(userId, "  internal-secret \n").block();

        assertNotNull(dto);
        assertEquals("mentor1@rikkeijobs.test", dto.email());
        assertEquals("MENTOR", dto.role());

        var recordedRequest = mockWebServer.takeRequest();
        assertEquals("internal-secret", recordedRequest.getHeader("X-Internal-Service-Token"));
    }
}
