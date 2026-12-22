package com.parasparte12.javaproject.services.ai;

import org.springframework.stereotype.Component;

/**
 * Builds the prompts sent to the chat model.
 *
 * <p>We use two messages:
 * <ul>
 *   <li><b>System</b> - rules for how the assistant should behave</li>
 *   <li><b>User</b> - retrieved code context + the actual question</li>
 * </ul>
 */
@Component
public class ChatPromptBuilder {

    public String systemPrompt(String repositoryFullName) {
        return """
                You are DevPilot, an expert assistant for the %s codebase.
                Answer using ONLY the provided code context.
                If the context is insufficient, say you are unsure.
                Each code chunk starts with a header like "// File: path (lines 10-40)".
                When you refer to code, cite the file path and line range from that header.
                Never invent file paths or line numbers that are not in the context.
                Be concise and technical.
                """.formatted(repositoryFullName);
    }

    public String userPrompt(String codeContext, String question) {
        return """
                Code context:
                %s

                User question:
                %s
                """.formatted(codeContext, question);
    }
}