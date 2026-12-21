package com.example.jobservice.candidatesearch.client;

import com.example.jobservice.candidatesearch.dto.PublicCandidate;

import java.util.List;
import java.util.UUID;

public interface PublicCandidateClient {
    record PublicCandidateBatchResult(List<PublicCandidate> items, boolean assessmentsDegraded) {}

    List<PublicCandidate> search(List<String> skillCodes, int page, int size);

    default List<UUID> listPublicUserIds() {
        return null;
    }

    default List<PublicCandidate> getByUserIds(List<UUID> userIds) {
        return null;
    }

    default PublicCandidateBatchResult getByUserIdsWithStatus(List<UUID> userIds) {
        List<PublicCandidate> items = getByUserIds(userIds);
        return new PublicCandidateBatchResult(items != null ? items : List.of(), false);
    }
}
