package com.parasparte12.javaproject.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.parasparte12.javaproject.dto.ChatMessageResponse;
import com.parasparte12.javaproject.dto.CitationDto;
import com.parasparte12.javaproject.entity.ChatMessage;
import com.parasparte12.javaproject.entity.MessageRole;
import com.parasparte12.javaproject.repository.ChatMessageRepository;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.json.JsonMapper;

/** The chat model and the database are mocks: no Ollama or Postgres needed. */
class ChatStreamHandlerTest {

    private final ChatModelTokens modelTokens = mock(ChatModelTokens.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CitationMapper citationMapper = mock(CitationMapper.class);
    private final ChatStreamHandler handler = new ChatStreamHandler(
            modelTokens, messages, citationMapper, JsonMapper.builder().build());

    private final UUID sessionId = UUID.randomUUID();
    private final ChatMessageResponse userMessage = new ChatMessageResponse(
            UUID.randomUUID(), MessageRole.USER, "How does login work?", List.of(), Instant.now(), false);

    @BeforeEach
    void saveReturnsTheMessageWithAnId() {
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> {
            ChatMessage message = invocation.getArgument(0);
            message.setId(UUID.randomUUID());
            message.setCreatedAt(Instant.now());
            return message;
        });
    }

    private void startStreaming(Flux<String> tokens) {
        when(modelTokens.stream(any(), any(), any())).thenReturn(tokens);
        handler.stream(sessionId, userMessage, new CitationSelector(List.of(), "question", 4, true),
                "system", List.of(), "question");
    }

    private ChatMessage savedMessage() {
        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void stopSavesThePartialAnswerAsStoppedAndCancelsTheModel() {
        Sinks.Many<String> model = Sinks.many().unicast().onBackpressureBuffer();
        AtomicBoolean cancelled = new AtomicBoolean();
        startStreaming(model.asFlux().doOnCancel(() -> cancelled.set(true)));
        model.tryEmitNext("Login uses ");
        model.tryEmitNext("GitHub OAuth");

        Optional<ChatMessageResponse> stopped = handler.stop(sessionId);

        assertTrue(stopped.isPresent());
        assertEquals("Login uses GitHub OAuth", stopped.get().content());
        assertTrue(stopped.get().stopped());
        assertTrue(savedMessage().isStopped());
        assertTrue(cancelled.get(), "the request to the model must be cancelled");

        // tokens arriving after Stop are ignored, and a second Stop finds nothing
        model.tryEmitNext(" and more");
        assertTrue(handler.stop(sessionId).isEmpty());
        verify(messages).save(any(ChatMessage.class));
    }

    @Test
    void finishedAnswerIsSavedNormallyAndCannotBeStoppedAfterwards() {
        startStreaming(Flux.just("All ", "done."));

        ChatMessage saved = savedMessage();
        assertEquals("All done.", saved.getContent());
        assertFalse(saved.isStopped());
        assertTrue(handler.stop(sessionId).isEmpty());
    }

    @Test
    void stopBeforeTheFirstTokenSavesNothing() {
        Sinks.Many<String> model = Sinks.many().unicast().onBackpressureBuffer();
        AtomicBoolean cancelled = new AtomicBoolean();
        startStreaming(model.asFlux().doOnCancel(() -> cancelled.set(true)));

        assertTrue(handler.stop(sessionId).isEmpty());
        assertTrue(cancelled.get());
        verify(messages, never()).save(any());
    }

    @Test
    void modelErrorSavesNothing() {
        startStreaming(Flux.concat(Flux.just("Half an "), Flux.error(new IllegalStateException("Ollama crashed"))));

        verify(messages, never()).save(any());
        assertTrue(handler.stop(sessionId).isEmpty());
    }

    @Test
    void stopForAnotherChatDoesNotTouchThisOne() {
        Sinks.Many<String> model = Sinks.many().unicast().onBackpressureBuffer();
        startStreaming(model.asFlux());
        model.tryEmitNext("text");

        assertTrue(handler.stop(UUID.randomUUID()).isEmpty());
        assertTrue(handler.stop(sessionId).isPresent());
    }

    @Test
    void savedChipsAreTheOnesChosenFromTheQuestionAndAnswer() {
        CitationDto app = new CitationDto("src/App.java", 1, 20, "java");
        CitationDto notes = new CitationDto("docs/notes-test.md", 1, 1, "markdown");
        when(modelTokens.stream(any(), any(), any())).thenReturn(Flux.just("It says hello."));

        handler.stream(sessionId, userMessage, new CitationSelector(List.of(app, notes),
                "What does notes-test.md say?", 4, true), "system", List.of(), "question");

        verify(citationMapper).toJson(List.of(notes));
    }
}
