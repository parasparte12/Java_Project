package com.parasparte12.javaproject.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.dto.ChatSessionResponse;
import com.parasparte12.javaproject.dto.CreateChatSessionRequest;
import com.parasparte12.javaproject.entity.ChatSession;
import com.parasparte12.javaproject.entity.IndexStatus;
import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.repository.ChatMessageRepository;
import com.parasparte12.javaproject.repository.ChatSessionRepository;
import com.parasparte12.javaproject.services.ai.ChatPromptBuilder;
import com.parasparte12.javaproject.services.ai.ChatStreamHandler;
import com.parasparte12.javaproject.services.ai.CitationMapper;
import com.parasparte12.javaproject.services.ai.CodeContextRetriever;
import com.parasparte12.javaproject.services.ai.RagProperties;

/** Creating chats with mocked repositories: no Postgres needed. */
class ChatServiceTest {

    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final RepoService repoService = mock(RepoService.class);
    private final ChatService service = new ChatService(sessions, messages, repoService,
            mock(CodeContextRetriever.class), mock(ChatPromptBuilder.class), mock(ChatStreamHandler.class),
            mock(CitationMapper.class), mock(RagProperties.class));

    private final UUID userId = UUID.randomUUID();
    private final UUID repoId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        Repository repo = Repository.builder().id(repoId).fullName("octo/demo")
                .indexStatus(IndexStatus.READY).build();
        when(repoService.requireOwned(repoId, userId)).thenReturn(repo);
        when(sessions.save(any(ChatSession.class))).thenAnswer(invocation -> {
            ChatSession session = invocation.getArgument(0);
            if (session.getId() == null) {
                session.setId(UUID.randomUUID());
            }
            return session;
        });
    }

    private ChatSession existingChat() {
        return ChatSession.builder().id(UUID.randomUUID()).userId(userId).repositoryId(repoId)
                .title("Chat with octo/demo").createdAt(Instant.now()).build();
    }

    @Test
    void newestChatWithoutMessagesIsReusedInsteadOfCreatingAnEmptyDuplicate() {
        ChatSession empty = existingChat();
        when(sessions.findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repoId)).thenReturn(List.of(empty));
        when(messages.existsBySessionId(empty.getId())).thenReturn(false);

        ChatSessionResponse first = service.createSession(userId, new CreateChatSessionRequest(repoId, null));
        ChatSessionResponse second = service.createSession(userId, new CreateChatSessionRequest(repoId, null));

        assertEquals(empty.getId(), first.id());
        assertEquals(empty.getId(), second.id());
    }

    @Test
    void newChatIsCreatedWhenTheNewestChatAlreadyHasMessages() {
        ChatSession used = existingChat();
        when(sessions.findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repoId)).thenReturn(List.of(used));
        when(messages.existsBySessionId(used.getId())).thenReturn(true);

        ChatSessionResponse created = service.createSession(userId, new CreateChatSessionRequest(repoId, null));

        assertNotEquals(used.getId(), created.id());
        verify(sessions, times(1)).save(any(ChatSession.class));
    }

    @Test
    void firstChatOfARepositoryIsCreated() {
        when(sessions.findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repoId)).thenReturn(List.of());

        ChatSessionResponse created = service.createSession(userId, new CreateChatSessionRequest(repoId, "Login flow"));

        assertEquals("Login flow", created.title());
    }
}
