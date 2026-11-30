package com.example.jobservice.shortlist.domain;

import java.io.Serializable;
import java.util.UUID;

public record JobShortlistId(UUID jobId, UUID userId) implements Serializable {
}

