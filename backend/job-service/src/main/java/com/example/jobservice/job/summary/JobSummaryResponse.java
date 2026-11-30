package com.example.jobservice.job.summary;

import java.util.UUID;

public record JobSummaryResponse(UUID id, String title, String status, long shortlistCount, long invitationCount) {}

