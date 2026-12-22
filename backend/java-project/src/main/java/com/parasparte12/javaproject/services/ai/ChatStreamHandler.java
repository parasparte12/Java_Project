package com.parasparte12.javaproject.services.ai;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.parasparte12.javaproject.dto.ChatMessageResponse;
import com.parasparte12.javaproject.entity.ChatMessage;
import com.parasparte12.javaproject.entity.MessageRole;
import com.parasparte12.javaproject.repository.ChatMessageRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.Disposable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generation step: streams the model's answer to the browser over SSE and saves it.
 *
 * <p>Every running answer is registered by chat session. It ends in exactly one of three ways:
 * the model finishes (saved normally), the user presses Stop or the browser goes away (the model
 * request is cancelled and the text so far is saved with {@code stopped = true}), or the model fails
 * (nothing is saved and the browser gets the error).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatStreamHandler {

    private final ChatModelTokens chatModelTokens;
    private final ChatMessageRepository chatMessageRepository;
    private final CitationMapper citationMapper;
    private final JsonMapper jsonMapper;

    /** Answers being generated right now, by chat session, so Stop can find them. */
    private final Map<UUID, ActiveReply> activeReplies = new ConcurrentHashMap<>();

    public SseEmitter stream(
            UUID sessionId,
            ChatMessageResponse savedUserMessage,
            CitationSelector citationSelector,
            String systemPrompt,
            List<Message> history,
            String userPrompt) {

        SseEmitter emitter = new SseEmitter(RagSettings.STREAM_TIMEOUT_MS);
        ActiveReply reply = new ActiveReply(sessionId, emitter, citationSelector);
        ActiveReply previous = activeReplies.put(sessionId, reply);
        if (previous != null) {
            previous.finish(true); // only one answer per chat at a time
        }

        emitter.onTimeout(() -> reply.finish(true));
        emitter.onError(error -> reply.finish(true));  // the browser went away
        emitter.onCompletion(() -> reply.finish(true)); // does nothing when the reply already ended

        try {
            emitter.send(SseEmitter.event().name("user_message").data(savedUserMessage));
            reply.start(chatModelTokens.stream(systemPrompt, history, userPrompt)
                    .subscribe(reply::append, reply::fail, () -> reply.finish(false)));
        } catch (Exception ex) {
            reply.fail(ex);
        }
        return emitter;
    }

    /**
     * Stops the answer being generated in this session: cancels the model request and saves the text so far.
     *
     * @return the saved partial answer, or empty when nothing was running or no text was generated yet
     */
    public Optional<ChatMessageResponse> stop(UUID sessionId) {
        ActiveReply reply = activeReplies.get(sessionId);
        return reply == null ? Optional.empty() : Optional.ofNullable(reply.finish(true));
    }

    /** One answer being streamed. All methods are safe to call from the model thread and the web thread. */
    private final class ActiveReply {

        private final UUID sessionId;
        private final SseEmitter emitter;
        private final CitationSelector citationSelector;
        private final StringBuilder text = new StringBuilder();
        private boolean finished;
        private Disposable subscription;

        ActiveReply(UUID sessionId, SseEmitter emitter, CitationSelector citationSelector) {
            this.sessionId = sessionId;
            this.emitter = emitter;
            this.citationSelector = citationSelector;
        }

        void start(Disposable modelSubscription) {
            boolean alreadyFinished;
            synchronized (this) {
                subscription = modelSubscription;
                alreadyFinished = finished;
            }
            if (alreadyFinished) {
                modelSubscription.dispose(); // Stop arrived before the model call was set up
            }
        }

        void append(String token) {
            boolean clientGone = false;
            synchronized (this) {
                if (finished) {
                    return;
                }
                text.append(token);
                try {
                    // send the token as a JSON string, e.g. "idents" or " the"
                    emitter.send(SseEmitter.event().name("token").data(jsonMapper.writeValueAsString(token)));
                } catch (Exception ex) {
                    clientGone = true;
                }
            }
            if (clientGone) {
                log.info("Browser left chat {} during an answer; saving the partial answer", sessionId);
                finish(true);
            }
        }

        /**
         * Ends the reply once: saves it (marked stopped or not), tells the browser, and cancels the model
         * request when stopped. Returns the saved message, or null if it had already ended or had no text.
         */
        ChatMessageResponse finish(boolean stopped) {
            String content;
            Disposable modelSubscription;
            synchronized (this) {
                if (finished) {
                    return null;
                }
                finished = true;
                content = text.toString();
                modelSubscription = subscription;
            }
            activeReplies.remove(sessionId, this);
            if (stopped && modelSubscription != null) {
                modelSubscription.dispose(); // cancels the HTTP request to Ollama
            }

            if (stopped && content.isBlank()) {
                completeQuietly();
                return null;
            }
            try {
                ChatMessage saved = chatMessageRepository.save(ChatMessage.builder()
                        .sessionId(sessionId)
                        .role(MessageRole.ASSISTANT)
                        .content(content)
                        // the chosen chips are saved, so the live answer and a reload show the same ones
                        .citations(citationMapper.toJson(citationSelector.select(content)))
                        .stopped(stopped)
                        .build());
                ChatMessageResponse response = toMessageResponse(saved);
                if (stopped) {
                    log.info("Answer in chat {} stopped after {} characters", sessionId, content.length());
                }
                sendQuietly("assistant_message", response);
                sendQuietly("done", "[DONE]");
                completeQuietly();
                return response;
            } catch (Exception ex) {
                log.error("Could not save the answer in chat {}", sessionId, ex);
                completeWithErrorQuietly(ex);
                return null;
            }
        }

        void fail(Throwable error) {
            synchronized (this) {
                if (finished) {
                    return;
                }
                finished = true;
            }
            activeReplies.remove(sessionId, this);
            log.error("Chat stream error in chat {}", sessionId, error);
            completeWithErrorQuietly(error);
        }

        /** The browser may already be gone (it pressed Stop or closed the tab), so sending can fail. */
        private void sendQuietly(String event, Object data) {
            try {
                emitter.send(SseEmitter.event().name(event).data(data));
            } catch (Exception ex) {
                log.debug("Could not send {} to chat {}: {}", event, sessionId, ex.getMessage());
            }
        }

        private void completeQuietly() {
            try {
                emitter.complete();
            } catch (Exception ex) {
                log.debug("Stream of chat {} was already closed", sessionId);
            }
        }

        private void completeWithErrorQuietly(Throwable error) {
            try {
                emitter.completeWithError(error);
            } catch (Exception ex) {
                log.debug("Stream of chat {} was already closed", sessionId);
            }
        }
    }

    private ChatMessageResponse toMessageResponse(ChatMessage message) {
        return new ChatMessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                citationMapper.fromJson(message.getCitations()),
                message.getCreatedAt(),
                message.isStopped());
    }
}
