package com.example.jobservice.candidatesearch.client;

import com.example.jobservice.candidatesearch.dto.PublicCandidate;

import java.util.List;
import java.util.UUID;

public interface PublicCandidateClient {
    List<PublicCandidate> search(List<String> skillCodes, int page, int size);

    default List<UUID> listPublicUserIds() {
        return null;
    }

    default List<PublicCandidate> getByUserIds(List<UUID> userIds) {
        return null;
    }
}
