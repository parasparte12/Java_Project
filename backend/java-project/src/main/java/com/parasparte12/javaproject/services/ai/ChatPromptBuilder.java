package com.parasparte12.javaproject.services.ai;

import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import com.parasparte12.javaproject.entity.MessageRole;

/**
 * Builds the prompts sent to the chat model.
 *
 * <p>The model receives, in this order:
 * <ul>
 *   <li><b>System</b> - rules for how the assistant should behave</li>
 *   <li><b>History</b> - the last few messages of the conversation, so follow-up questions make sense</li>
 *   <li><b>User</b> - retrieved code context + the actual question</li>
 * </ul>
 */
@Component
public class ChatPromptBuilder {

    public String systemPrompt(String repositoryFullName) {
        return """
                You are RepoLens, an expert assistant for the %s codebase.
                Answer using ONLY the provided code context.
                If the context is insufficient, say you are unsure.
                Each code chunk starts with a header like "// File: path (lines 10-40)".
                When you refer to code, cite the file path and line range from that header.
                Never invent file paths or line numbers that are not in the context.
                Earlier messages of the conversation may be included; use them to understand follow-up
                questions, but base every statement about the code on the code context.
                Be concise and technical.
                """.formatted(repositoryFullName);
    }

    public String userPrompt(RetrievedContext context, String question) {
        if (!context.hasContext()) {
            return """
                    Code context:
                    (none) No code in the indexed repository was relevant enough to this question.

                    Tell the user honestly that you could not find relevant code for this question in the
                    indexed repository. Suggest how to rephrase it, for example by naming a class, file or
                    feature. Do not guess, and do not invent file paths, line numbers or code.

                    User question:
                    %s
                    """.formatted(question);
        }
        return """
                Code context:
                %s

                User question:
                %s
                """.formatted(context.contextText(), question);
    }

    /** Turns earlier conversation turns into chat messages for the model. */
    public List<Message> historyMessages(List<ConversationHistory.Turn> turns) {
        return turns.stream()
                .map(turn -> turn.role() == MessageRole.USER
                        ? (Message) new UserMessage(turn.content())
                        : new AssistantMessage(turn.content()))
                .toList();
    }
}
