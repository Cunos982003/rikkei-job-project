package com.example.profileservice.service;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class Step0FoundationTest {

    @Test
    void profileVisibility_allowsPublicAndStaffAdmin_blocksPrivateForOthers() {
        CandidateProfileRepository repo = mock(CandidateProfileRepository.class);
        ProfileVisibilityService service = new ProfileVisibilityService(repo);

        UUID ownerId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();

        // Own profile -> always true
        assertThat(service.canViewProfile(ownerId, ownerId)).isTrue();

        // Missing profile -> false
        when(repo.findByUserId(ownerId)).thenReturn(Optional.empty());
        assertThat(service.canViewProfile(viewerId, ownerId)).isFalse();

        // PRIVATE profile -> false for other user, true for STAFF/ADMIN
        CandidateProfile privateProfile = CandidateProfile.builder()
                .userId(ownerId)
                .visibility(Visibility.PRIVATE)
                .build();
        when(repo.findByUserId(ownerId)).thenReturn(Optional.of(privateProfile));
        assertThat(service.canViewProfile(viewerId, ownerId, "CANDIDATE")).isFalse();
        assertThat(service.canViewProfile(viewerId, ownerId, "STAFF")).isTrue();
        assertThat(service.canViewProfile(viewerId, ownerId, "ROLE_ADMIN")).isTrue();

        // PUBLIC profile -> true for other user
        CandidateProfile publicProfile = CandidateProfile.builder()
                .userId(ownerId)
                .visibility(Visibility.PUBLIC)
                .build();
        when(repo.findByUserId(ownerId)).thenReturn(Optional.of(publicProfile));
        assertThat(service.canViewProfile(viewerId, ownerId, "HR")).isTrue();
    }
}
