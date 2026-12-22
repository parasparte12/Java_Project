package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EvalQuestionResponse(
        UUID id,
        String question,
        List<String> expectedPaths,
        List<String> keywords,
        Instant createdAt) {
}
