package com.parasparte12.javaproject.dto;

/** How many default questions were added, and how many were skipped (duplicate or no matching file). */
public record EvalSeedResponse(
        int added,
        int skipped) {
}
