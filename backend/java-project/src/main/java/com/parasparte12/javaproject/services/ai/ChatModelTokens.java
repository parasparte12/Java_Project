package com.parasparte12.javaproject.services.ai;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;

/**
 * Asks the chat model for an answer as a stream of text pieces (tokens).
 * Cancelling the subscription stops the request to Ollama, so the model stops generating.
 */
@Component
@RequiredArgsConstructor
public class ChatModelTokens {

    private final ChatModel chatModel;

    public Flux<String> stream(String systemPrompt, List<Message> history, String userPrompt) {
        return ChatClient.builder(chatModel)
                .build()
                .prompt()
                .system(systemPrompt)
                .messages(history) // earlier turns go between the rules and the new question
                .user(userPrompt)
                .stream()
                .content();
    }
}
