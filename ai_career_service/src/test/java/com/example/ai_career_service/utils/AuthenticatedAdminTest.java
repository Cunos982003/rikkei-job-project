package com.example.ai_career_service.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AuthenticatedAdminTest {

    @Test
    void acceptsAdminAndRoleAdmin() {
        UUID expected = UUID.fromString("00000000-0000-0000-0000-000000000099");
        assertThat(AuthenticatedAdmin.requireAdminId(null, expected.toString(), "ADMIN")).isEqualTo(expected);
        assertThat(AuthenticatedAdmin.requireAdminId(() -> expected.toString(), null, "ROLE_ADMIN")).isEqualTo(expected);
    }

    @Test
    void rejectsNonAdminWithForbidden() {
        assertThatThrownBy(() -> AuthenticatedAdmin.requireAdminId(null, "00000000-0000-0000-0000-000000000099", "CANDIDATE"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> AuthenticatedAdmin.requireAdminId(null, "00000000-0000-0000-0000-000000000099", null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void rejectsMissingOrInvalidUuidWithUnauthorized() {
        assertThatThrownBy(() -> AuthenticatedAdmin.requireAdminId(null, null, "ADMIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> AuthenticatedAdmin.requireAdminId(null, "not-a-uuid", "ADMIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
}
