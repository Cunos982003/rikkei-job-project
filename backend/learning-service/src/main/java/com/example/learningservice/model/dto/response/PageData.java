package com.example.learningservice.model.dto.response;

import java.util.List;

public record PageData<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <T> PageData<T> of(List<T> items, int page, int size, long totalElements) {
        int safeSize = Math.max(size, 1);
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        return new PageData<>(items, Math.max(page, 0), safeSize, totalElements, totalPages);
    }
}
