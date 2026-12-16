package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.UUID;

import com.parasparte12.javaproject.entity.IndexStatus;

public record IndexStatusResponse(
        UUID id,
        IndexStatus indexStatus,
        int filesTotal,
        int filesProcessed,
        int chunkCount,
        Instant indexedAt,
        String errorMessage) {
}