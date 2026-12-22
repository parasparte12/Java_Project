package com.parasparte12.javaproject.services;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.parasparte12.javaproject.dto.ChatMessageResponse;
import com.parasparte12.javaproject.dto.ChatSessionResponse;
import com.parasparte12.javaproject.dto.CreateChatSessionRequest;
import com.parasparte12.javaproject.entity.ChatMessage;
import com.parasparte12.javaproject.entity.ChatSession;
import com.parasparte12.javaproject.entity.MessageRole;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.exceptions.BadRequestException;
import com.parasparte12.javaproject.exceptions.NotFoundException;
import com.parasparte12.javaproject.repository.ChatMessageRepository;
import com.parasparte12.javaproject.repository.ChatSessionRepository;
import com.parasparte12.javaproject.services.ai.ChatPromptBuilder;
import com.parasparte12.javaproject.services.ai.ChatStreamHandler;
import com.parasparte12.javaproject.services.ai.CitationSelector;
import com.parasparte12.javaproject.services.ai.CitationMapper;
import com.parasparte12.javaproject.services.ai.CodeContextRetriever;
import com.parasparte12.javaproject.services.ai.ConversationHistory;
import com.parasparte12.javaproject.services.ai.FollowUpRewriter;
import com.parasparte12.javaproject.services.ai.RagProperties;

import lombok.RequiredArgsConstructor;

/**
 * Chat use-cases: sessions, message history, and streaming RAG replies.
 *
 * <p>{@link #streamReply} orchestrates the full flow:
 * validate -> save user message -> retrieve code context -> build prompts -> stream AI reply.
 * Each step is implemented in a dedicated class under {@code services.ai}.
 */
@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final RepoService repoService;
    private final CodeContextRetriever codeContextRetriever;
    private final ChatPromptBuilder chatPromptBuilder;
    private final ChatStreamHandler chatStreamHandler;
    private final CitationMapper citationMapper;
    private final RagProperties ragProperties;

    @Transactional
    public ChatSessionResponse createSession(UUID userId, CreateChatSessionRequest request) {
        Repository repo = repoService.requireOwned(request.repositoryId(), userId);
        if (!repo.hasSearchableIndex()) {
            throw new BadRequestException("Repository must be indexed before chatting");
        }

        String title = request.title() != null && !request.title().isBlank()
                ? request.title()
                : "Chat with " + repo.getFullName();

        // Reuse the newest chat if nothing was asked in it yet, so a double first visit or repeated
        // "New chat" clicks do not leave a pile of empty chats.
        Optional<ChatSession> emptyChat = chatSessionRepository
                .findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repo.getId()).stream()
                .findFirst()
                .filter(latest -> !chatMessageRepository.existsBySessionId(latest.getId()));
        if (emptyChat.isPresent()) {
            ChatSession reused = emptyChat.get();
            reused.setTitle(title);
            return toSessionResponse(chatSessionRepository.save(reused));
        }

        ChatSession session = ChatSession.builder()
                .userId(userId)
                .repositoryId(repo.getId())
                .title(title)
                .build();
        session = chatSessionRepository.save(session);
        return toSessionResponse(session);
    }

    @Transactional(readOnly = true)
    public List<ChatSessionResponse> listSessions(UUID userId, UUID repositoryId) {
        repoService.requireOwned(repositoryId, userId);
        return chatSessionRepository
                .findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repositoryId)
                .stream()
                .map(this::toSessionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> getMessages(UUID userId, UUID sessionId) {
        ChatSession session = requireSession(userId, sessionId);
        return chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId()).stream()
                .map(this::toMessageResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ChatSession requireSession(UUID userId, UUID sessionId) {
        return chatSessionRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Chat session not found"));
    }

    public SseEmitter streamReply(UUID userId, UUID sessionId, String userContent) {
        // 1. Ensure the session exists and the repo has an index (a re-index may be running)
        ChatSession session = requireSession(userId, sessionId);
        Repository repo = repoService.requireOwned(session.getRepositoryId(), userId);
        if (!repo.hasSearchableIndex()) {
            throw new BadRequestException("Repository is not ready for chat");
        }

        // 2. Load the earlier messages (before saving the new one), then persist the user's message
        List<ConversationHistory.Turn> earlier = chatMessageRepository
                .findBySessionIdOrderByCreatedAtAsc(session.getId()).stream()
                .map(m -> new ConversationHistory.Turn(m.getRole(), m.getContent()))
                .toList();
        ChatMessage userMessage = chatMessageRepository.save(ChatMessage.builder()
                .sessionId(session.getId())
                .role(MessageRole.USER)
                .content(userContent)
                .build());

        // 3. RAG retrieval - a follow-up like "how is it stored?" is searched together with the previous question
        String searchQuery = FollowUpRewriter.searchQuery(userContent, lastUserQuestion(earlier));
        var retrievedContext = codeContextRetriever.retrieve(repo, searchQuery);

        // 4. Build LLM prompts: rules, recent conversation (bounded), retrieved context + question
        String systemPrompt = chatPromptBuilder.systemPrompt(repo.getFullName());
        var history = chatPromptBuilder.historyMessages(ConversationHistory.select(
                earlier, ragProperties.historyMessages(), ragProperties.historyMaxChars()));
        String userPrompt = chatPromptBuilder.userPrompt(retrievedContext, userContent);

        // 5. Stream the model's response to the client (SSE). The chips are chosen when the answer is saved,
        //    from what the question and the answer name; the model still gets every retrieved chunk.
        var citationSelector = new CitationSelector(retrievedContext.citations(), userContent,
                ragProperties.maxCitations(), ragProperties.citationsFromAnswer());
        return chatStreamHandler.stream(
                session.getId(),
                toMessageResponse(userMessage),
                citationSelector,
                systemPrompt,
                history,
                userPrompt);
    }

    /**
     * Stops the answer being generated in this chat and saves the text so far, marked as stopped.
     *
     * @return the saved partial answer, or empty when no answer was running or it had no text yet
     */
    public Optional<ChatMessageResponse> stopReply(UUID userId, UUID sessionId) {
        ChatSession session = requireSession(userId, sessionId);
        return chatStreamHandler.stop(session.getId());
    }

    private static String lastUserQuestion(List<ConversationHistory.Turn> earlier) {
        for (int i = earlier.size() - 1; i >= 0; i--) {
            if (earlier.get(i).role() == MessageRole.USER) {
                return earlier.get(i).content();
            }
        }
        return null;
    }

    private ChatSessionResponse toSessionResponse(ChatSession session) {
        return new ChatSessionResponse(
                session.getId(),
                session.getRepositoryId(),
                session.getTitle(),
                session.getCreatedAt());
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