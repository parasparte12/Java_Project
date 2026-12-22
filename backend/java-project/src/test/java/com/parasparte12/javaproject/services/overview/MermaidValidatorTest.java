package com.parasparte12.javaproject.services.overview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MermaidValidatorTest {

    private static final String GOOD = """
            flowchart LR
              UI[React frontend] --> API[Spring Boot API]
              API --> DB[(PostgreSQL)]
              API -->|embeddings| LLM[Ollama]
            """;

    @Test
    void smallFlowchartIsAcceptedAndTrimmed() {
        MermaidValidator.Result result = MermaidValidator.validate(GOOD);

        assertTrue(result.valid());
        assertNull(result.problem());
        assertTrue(result.diagram().startsWith("flowchart LR\nUI[React frontend] --> API[Spring Boot API]"));
    }

    @Test
    void codeFencesAndSemicolonsAndSubgraphsAreFine() {
        String text = """
                ```mermaid
                graph TD;
                  subgraph Backend
                    A[Controller] --> B[Service];
                  end
                ```
                """;

        assertTrue(MermaidValidator.validate(text).valid());
    }

    @Test
    void otherDiagramTypesAreRejected() {
        assertEquals("only flowcharts are allowed",
                MermaidValidator.validate("sequenceDiagram\n  A->>B: hi").problem());
        assertEquals("only flowcharts are allowed",
                MermaidValidator.validate("%%{init: {'securityLevel': 'loose'}}%%\nflowchart LR\nA-->B").problem());
    }

    @Test
    void clickHandlersStylesAndLinksAreRejected() {
        assertFalse(MermaidValidator.validate("flowchart LR\nA-->B\nclick A callback").valid());
        assertFalse(MermaidValidator.validate("flowchart LR\nA-->B\nstyle A fill:red").valid());
        assertFalse(MermaidValidator.validate("flowchart LR\nA-->B\nclassDef big font-size:20px").valid());
        assertFalse(MermaidValidator.validate("flowchart LR\nA[see https://evil.example] --> B").valid());
    }

    @Test
    void htmlAndUnusualCharactersAreRejected() {
        assertEquals("the diagram contains characters that are not allowed",
                MermaidValidator.validate("flowchart LR\nA[<img src=x onerror=alert(1)>] --> B").problem());
        assertFalse(MermaidValidator.validate("flowchart LR\nA[#quot;x#quot;] --> B").valid());
        assertFalse(MermaidValidator.validate("flowchart LR\nA[a & b] --> B").valid());
    }

    @Test
    void tooLargeDiagramsAreRejected() {
        StringBuilder many = new StringBuilder("flowchart LR\n");
        for (int i = 0; i < MermaidValidator.MAX_LINES; i++) {
            many.append("N").append(i).append(" --> N").append(i + 1).append('\n');
        }
        assertEquals("the diagram is too large", MermaidValidator.validate(many.toString()).problem());

        String longLabel = "flowchart LR\nA[" + "x".repeat(MermaidValidator.MAX_CHARS) + "] --> B";
        assertEquals("the diagram is too large", MermaidValidator.validate(longLabel).problem());
    }

    @Test
    void diagramWithoutConnectionsOrTextIsRejected() {
        assertEquals("the diagram has no connections", MermaidValidator.validate("flowchart LR\nA[Alone]").problem());
        assertEquals("no diagram was written", MermaidValidator.validate(null).problem());
        assertEquals("no diagram was written", MermaidValidator.validate("```\n```").problem());
    }
}
