package com.parasparte12.javaproject.services.overview;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Asks the local chat model for the overview text. The answer is only parsed and validated, never executed. */
@Component
@RequiredArgsConstructor
public class OverviewWriter {

    private final ChatModel chatModel;

    public String write(String userPrompt) {
        return ChatClient.builder(chatModel)
                .build()
                .prompt()
                .system(OverviewPrompt.SYSTEM)
                .user(userPrompt)
                .call()
                .content();
    }
}
