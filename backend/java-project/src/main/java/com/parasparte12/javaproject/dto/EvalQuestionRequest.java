package com.parasparte12.javaproject.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record EvalQuestionRequest(
        @NotBlank(message = "Question is required") @Size(max = 1000) String question,
        @NotEmpty(message = "Add at least one expected file path") @Size(max = 20) List<String> expectedPaths,
        @Size(max = 20) List<String> keywords) {
}
