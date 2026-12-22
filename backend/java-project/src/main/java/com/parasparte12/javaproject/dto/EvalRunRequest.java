package com.parasparte12.javaproject.dto;

import jakarta.validation.constraints.Size;

/** {@code label} is optional, for example "baseline" or "hybrid". */
public record EvalRunRequest(
        @Size(max = 100) String label) {
}
