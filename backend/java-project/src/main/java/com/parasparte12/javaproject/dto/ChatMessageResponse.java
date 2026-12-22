package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.parasparte12.javaproject.entity.MessageRole;

public record ChatMessageResponse(
        UUID id,
        MessageRole role,
        String content,
        List<CitationDto> citations,
        Instant createdAt,
        boolean stopped) {
}