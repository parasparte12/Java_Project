package com.parasparte12.javaproject.services.ai;

import java.util.List;

import com.parasparte12.javaproject.dto.CitationDto;

public record RetrievedContext(
        List<CitationDto> citations,
        String contextText) {
}