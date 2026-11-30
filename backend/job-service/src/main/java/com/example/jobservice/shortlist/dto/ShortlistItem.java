package com.example.jobservice.shortlist.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ShortlistItem(UUID userId, String fullName, String avatarUrl, String title, String program, BigDecimal score) {}

