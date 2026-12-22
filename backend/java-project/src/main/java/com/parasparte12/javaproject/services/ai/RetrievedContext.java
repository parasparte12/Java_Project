package com.parasparte12.javaproject.services.ai;

import java.util.List;

import com.parasparte12.javaproject.dto.CitationDto;

public record RetrievedContext(
        List<CitationDto> citations,
        String contextText) {

    /** No relevant code was found: no citations and no context text. */
    public static RetrievedContext empty() {
        return new RetrievedContext(List.of(), "");
    }

    public boolean hasContext() {
        return contextText != null && !contextText.isBlank();
    }
}
