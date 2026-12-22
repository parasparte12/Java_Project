package com.parasparte12.javaproject.services.overview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class OverviewPromptTest {

    private final RepoFacts facts = RepoFactsCollector.collect(List.of(
            "README.md", "backend/pom.xml", "backend/src/main/java/demo/DemoApplication.java", "frontend/package.json",
            "frontend/src/main.jsx"));

    @Test
    void promptContainsTheFactsAndTheReadme() {
        String prompt = OverviewPrompt.userPrompt("octo/demo", facts, "# Demo\nA demo app.");

        assertTrue(prompt.contains("Repository: octo/demo"));
        assertTrue(prompt.contains("backend (Maven), frontend (npm)"));
        assertTrue(prompt.contains("backend/src/main/java/demo/DemoApplication.java"));
        assertTrue(prompt.contains("A demo app."));
        assertTrue(prompt.contains("flowchart LR"));
    }

    @Test
    void longReadmeIsCutAndMissingFactsAreSaidPlainly() {
        RepoFacts empty = RepoFactsCollector.collect(List.of());
        String prompt = OverviewPrompt.userPrompt("octo/empty", empty, "x".repeat(10_000));

        assertTrue(prompt.contains("none found"));
        assertFalse(prompt.contains("x".repeat(OverviewPrompt.MAX_README_CHARS + 1)));
        assertTrue(OverviewPrompt.userPrompt("octo/empty", empty, null).contains("(no README)"));
    }

    @Test
    void summaryAndMermaidBlockAreSeparated() {
        String output = """
                1. **SUMMARY:** DevPilot lets you chat with a GitHub repository.
                It has a Spring Boot backend and a React frontend.

                2. Mermaid flowchart:
                ```mermaid
                flowchart LR
                  UI[Frontend] --> API[Backend]
                ```
                """;

        OverviewPrompt.Parsed parsed = OverviewPrompt.parse(output);

        assertEquals("DevPilot lets you chat with a GitHub repository. It has a Spring Boot backend and a React frontend.",
                parsed.summary());
        assertEquals("flowchart LR\n  UI[Frontend] --> API[Backend]", parsed.mermaid());
    }

    @Test
    void flowchartInAPlainCodeBlockOrWithoutFencesIsFound() {
        assertEquals("graph TD\nA --> B",
                OverviewPrompt.parse("Summary: Small app.\n```\ngraph TD\nA --> B\n```").mermaid());

        OverviewPrompt.Parsed bare = OverviewPrompt.parse("SUMMARY: Small app.\nflowchart LR\nA --> B");
        assertEquals("Small app.", bare.summary());
        assertEquals("flowchart LR\nA --> B", bare.mermaid());
    }

    @Test
    void answerWithoutDiagramKeepsTheSummary() {
        OverviewPrompt.Parsed parsed = OverviewPrompt.parse("SUMMARY: Only text here.");

        assertEquals("Only text here.", parsed.summary());
        assertNull(parsed.mermaid());
    }

    @Test
    void emptyAnswerGivesEmptyResult() {
        assertEquals("", OverviewPrompt.parse(null).summary());
        assertNull(OverviewPrompt.parse("  ").mermaid());
    }

    @Test
    void veryLongSummaryIsCutAtASentenceEnd() {
        String summary = OverviewPrompt.cleanSummary("Short sentence. ".repeat(200));

        assertTrue(summary.length() <= OverviewPrompt.MAX_SUMMARY_CHARS);
        assertTrue(summary.endsWith("."));
    }

    @Test
    void danglingListMarkerAtTheEndIsRemoved() {
        assertEquals("A Spring Boot app. It has a React frontend.",
                OverviewPrompt.cleanSummary("SUMMARY: A Spring Boot app.\nIt has a React frontend.\n2."));
        assertEquals("A Spring Boot app.", OverviewPrompt.cleanSummary("A Spring Boot app. 3)"));
        assertEquals("A Spring Boot app.", OverviewPrompt.cleanSummary("A Spring Boot app.\n-"));
        // a number that ends a real sentence is kept
        assertEquals("It uses Java 21.", OverviewPrompt.cleanSummary("It uses Java 21."));
    }
}
