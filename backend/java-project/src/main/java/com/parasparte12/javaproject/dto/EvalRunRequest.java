package com.parasparte12.javaproject.dto;

import jakarta.validation.constraints.Size;

/**
 * Both fields are optional. {@code label}: for example "baseline" or "hybrid".
 * {@code hybrid}: true for hybrid search, false for plain vector search; null uses {@code app.rag.hybrid-enabled}.
 */
public record EvalRunRequest(
        @Size(max = 100) String label,
        Boolean hybrid) {
}
