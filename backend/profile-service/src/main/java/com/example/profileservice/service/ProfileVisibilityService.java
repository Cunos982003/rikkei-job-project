package com.example.profileservice.service;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.repository.CandidateProfileRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
public class ProfileVisibilityService {

    private CandidateProfileRepository candidateProfileRepository;

    public ProfileVisibilityService() {
    }

    @Autowired
    public ProfileVisibilityService(CandidateProfileRepository candidateProfileRepository) {
        this.candidateProfileRepository = candidateProfileRepository;
    }

    /**
     * Checks if the requester can view the target user's profile.
     * Own profile and STAFF/ADMIN are visible; other users can view only when visibility is PUBLIC.
     * Returns false to trigger 404 (not 403) to avoid user enumeration.
     */
    public boolean canViewProfile(UUID requesterId, UUID targetUserId) {
        return canViewProfile(requesterId, targetUserId, null);
    }

    public boolean canViewProfile(UUID requesterId, UUID targetUserId, String requesterRole) {
        if (requesterId == null || targetUserId == null) {
            return false;
        }
        if (requesterId.equals(targetUserId)) {
            return true;
        }
        if (requesterRole != null && !requesterRole.isBlank()) {
            String normalizedRole = requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
            if ("STAFF".equals(normalizedRole) || "ADMIN".equals(normalizedRole)) {
                return true;
            }
        }
        if (candidateProfileRepository == null) {
            return false;
        }
        return isPublicProfile(targetUserId);
    }

    public boolean isPublicProfile(UUID targetUserId) {
        if (targetUserId == null || candidateProfileRepository == null) {
            return false;
        }
        return candidateProfileRepository.findByUserId(targetUserId)
                .map(profile -> profile.getVisibility() == Visibility.PUBLIC)
                .orElse(false);
    }
}